# Release shrinking. Nothing in this app is loaded by reflection.
-keepattributes SourceFile,LineNumberTable
-renamesourcefileattribute SourceFile

# androidx.security ships its own consumer rules for Tink.
# These annotations are compile-only and are not in the APK.
-dontwarn com.google.errorprone.annotations.CanIgnoreReturnValue
-dontwarn com.google.errorprone.annotations.CheckReturnValue
-dontwarn com.google.errorprone.annotations.Immutable
-dontwarn com.google.errorprone.annotations.RestrictedApi
-dontwarn javax.annotation.Nullable
-dontwarn javax.annotation.concurrent.GuardedBy

# FileProvider is named from the manifest and must survive shrinking.
-keep class androidx.core.content.FileProvider { *; }

# WorkManager instantiates workers by reflection from the class name it stored.
-keep class * extends androidx.work.ListenableWorker {
    public <init>(android.content.Context, androidx.work.WorkerParameters);
}
-keep class com.rollcalltrack.app.alerts.AlertWorker { *; }

# Models written into encrypted prefs. Keep them so a future reader is not broken by renaming.
-keep class com.rollcalltrack.app.data.SavedBill { *; }
-keep class com.rollcalltrack.app.data.WatchItem { *; }
-keep class com.rollcalltrack.app.data.RollCall { *; }
-keep class com.rollcalltrack.app.data.Trade { *; }
-keep class com.rollcalltrack.app.data.Member { *; }
-keep class com.rollcalltrack.app.data.AlertHit { *; }
