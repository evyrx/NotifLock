package dev.evyrx.NotifLock;

import android.util.Log;

import java.lang.reflect.Executable;
import java.lang.reflect.Method;

import io.github.libxposed.api.XposedModule;

/**
 * Entry point for the modern libxposed API (LSPosed 2.x, Vector 2.1 and later). The framework
 * finds this class through META-INF/xposed/java_init.list; the scope in META-INF/xposed/scope.list
 * is "system" (system_server). All hook logic lives in {@link SystemHook}.
 */
public class ModuleEntry extends XposedModule {
    private static final String TAG = "NotifLock";

    @Override
    public void onSystemServerStarting(SystemServerStartingParam param) {
        SystemHook.install(param.getClassLoader(), new SystemHook.Host() {
            @Override
            public void hookAfter(Method method, SystemHook.AfterCall callback) {
                hook((Executable) method).intercept(chain -> {
                    Object[] args = chain.getArgs().toArray();
                    Object result = chain.proceed(args);
                    try {
                        callback.after(chain.getThisObject(), args);
                    } catch (Throwable t) {
                        // A failure in our code must never break the original method.
                        ModuleEntry.this.log(Log.WARN, TAG, "Hook callback failed: " + t);
                    }
                    return result;
                });
            }

            @Override
            public void log(String message) {
                ModuleEntry.this.log(Log.INFO, TAG, message);
            }

            @Override
            public String framework() {
                return getFrameworkName() + " " + getFrameworkVersion() + " (libxposed API "
                        + getApiVersion() + ")";
            }
        });
    }
}
