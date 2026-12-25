# R8 rules for the release build.

# The hook half runs inside system_server. The framework creates the entry class by the name in
# META-INF/xposed/java_init.list and calls its methods, and the hook code reads its own fields by
# name (Reflect), so none of it may be renamed or removed.
-keep class dev.evyrx.NotifLock.ModuleEntry** { *; }
-keep class dev.evyrx.NotifLock.SystemHook** { *; }
-keep class dev.evyrx.NotifLock.Protocol { *; }
-keep class dev.evyrx.NotifLock.Reflect { *; }

# libxposed is provided by the framework on the phone (compileOnly), so R8 does not see its classes.
# Anything that extends or implements it is called from outside the app.
-keep class * extends io.github.libxposed.api.** { *; }
-keep class * implements io.github.libxposed.api.** { *; }
-dontwarn io.github.libxposed.api.**

# The view model is created by reflection through its Application constructor.
-keepclassmembers class * extends androidx.lifecycle.AndroidViewModel {
    <init>(android.app.Application);
}
