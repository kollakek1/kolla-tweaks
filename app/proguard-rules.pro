# libxposed API 102 module rules (from libxposed/api README).
# Keep the single entry class and rewrite META-INF/xposed/java_init.list when R8 renames it.
-adaptresourcefilecontents META-INF/xposed/java_init.list
-keep,allowoptimization,allowobfuscation public class * extends io.github.libxposed.api.XposedModule {
    public <init>();
}
-dontwarn io.github.libxposed.annotation.**

# App-side service client + XposedProvider (vendored JARs have no consumer rules).
-keep class io.github.libxposed.service.** { *; }
-keep class io.github.libxposed.api.** { *; }

# Hook suites and hosts are referenced directly from FeatureCatalog/KollaXposedModule, so R8
# keeps what is reachable. Keep the Xposed entry package names readable in crash reports.
-keepnames class com.kolla.tweaks.xposed.** { *; }

# org.json is part of the Android platform.
-dontwarn org.json.**
