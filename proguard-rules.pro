-keep,allowoptimization class com.daxiaamu.xposed.qomolangma.PopupControl {
    public <init>();
    public void onModuleLoaded(io.github.libxposed.api.XposedModuleInterface$ModuleLoadedParam);
    public void onPackageReady(io.github.libxposed.api.XposedModuleInterface$PackageReadyParam);
}

-keep,allowoptimization class com.daxiaamu.xposed.qomolangma.ModuleSettings {
    public <init>();
}

-keep,allowoptimization class com.daxiaamu.xposed.qomolangma.SettingsActivity {
    public <init>();
}

-keep,allowoptimization class io.github.libxposed.service.XposedProvider {
    public <init>();
}

-keepclassmembers,allowoptimization class * implements android.os.Parcelable {
    public static final android.os.Parcelable$Creator CREATOR;
}

# These annotations are used by dependencies during compilation and debugging.
-dontwarn androidx.annotation.NonNull
-dontwarn androidx.annotation.Nullable
-dontwarn kotlin.jvm.internal.SourceDebugExtension
