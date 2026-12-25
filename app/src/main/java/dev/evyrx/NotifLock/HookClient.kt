package dev.evyrx.NotifLock

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.coroutines.resume

/**
 * Sends one command to the hook in system_server (an ordered broadcast to the package "android") and
 * waits for its answer. It never throws: a missing module, a refused broadcast and a timeout all end
 * as [HookResult.NoAnswer].
 */
class HookClient(context: Context) {
    private val context = context.applicationContext

    suspend fun send(command: String, extras: Bundle? = null): HookResult {
        val result = withTimeoutOrNull(TIMEOUT_MS) {
            suspendCancellableCoroutine<HookResult> { cont ->
                val receiver = object : BroadcastReceiver() {
                    override fun onReceive(c: Context, i: Intent) {
                        val answer = when (resultCode) {
                            CODE_OK -> {
                                val reply = getResultExtras(false)
                                if (reply != null) HookResult.Ok(HookReply(reply), resultData)
                                else HookResult.NoAnswer
                            }
                            CODE_ERROR -> HookResult.HookError
                            else -> HookResult.NoAnswer
                        }
                        if (cont.isActive) cont.resume(answer)
                    }
                }
                try {
                    val intent = Intent(command).setPackage("android").addFlags(Intent.FLAG_RECEIVER_FOREGROUND)
                    if (extras != null) intent.putExtras(extras)
                    context.sendOrderedBroadcast(
                        intent, null, receiver, Handler(Looper.getMainLooper()), 0, null, null,
                    )
                } catch (e: RuntimeException) {
                    if (cont.isActive) cont.resume(HookResult.NoAnswer)
                }
            }
        }
        return result ?: HookResult.NoAnswer
    }

    private companion object {
        const val TIMEOUT_MS = 10_000L
        const val CODE_OK = 1
        const val CODE_ERROR = 2
    }
}
