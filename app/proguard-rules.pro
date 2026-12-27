# ============================================================
# SempoaMY - Peraturan Pengoptimuman R8 / ProGuard (Release)
# ============================================================

# Kekalkan maklumat asas pengecualian & kelas dalaman untuk kestabilan
-keepattributes Signature,InnerClasses,EnclosingMethod,SourceFile,LineNumberTable
-renamesourcefileattribute SourceFile

# Kekalkan Custom View XML (AbacusView) serta semua konstruktor View
-keep public class com.muzrc.sempoamy.ui.AbacusView {
    public <init>(android.content.Context);
    public <init>(android.content.Context, android.util.AttributeSet);
    public <init>(android.content.Context, android.util.AttributeSet, int);
    public void set*(...);
}

# Kekalkan komponen Android terdaftar dalam AndroidManifest.xml
-keep public class com.muzrc.sempoamy.SempoaApp { *; }
-keep public class com.muzrc.sempoamy.MainActivity { *; }
-keep public class com.muzrc.sempoamy.updater.ApkDownloadService { *; }

# Kekalkan model data, enum & kelas keadaan kemas kini
-keep class com.muzrc.sempoamy.model.** { *; }
-keep class com.muzrc.sempoamy.updater.UpdateInfo { *; }
-keep class com.muzrc.sempoamy.updater.UpdateCheckResult { *; }
-keep class com.muzrc.sempoamy.updater.UpdateCheckResult$* { *; }
-keep class com.muzrc.sempoamy.updater.DownloadState { *; }
-keep class com.muzrc.sempoamy.updater.DownloadState$* { *; }

# Kekalkan enum values()/valueOf() Kotlin
-keepclassmembers enum * {
    public static **[] values();
    public static ** valueOf(java.lang.String);
}

# Kekalkan FileProvider AndroidX untuk In-App Auto-Installer
-keep class androidx.core.content.FileProvider { *; }

# Buang log debug ringan dalam binaan release jika ada
-assumenosideeffects class android.util.Log {
    public static int d(...);
    public static int v(...);
}
