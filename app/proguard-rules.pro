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
