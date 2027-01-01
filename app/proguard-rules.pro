# ProGuard / R8 keep rules for NextGenTV release builds

# Room generated implementations
-keep class * extends androidx.room.RoomDatabase
-dontwarn androidx.room.paging.**

# Moshi reflection & adapters
-keepclassmembers class * {
    @com.squareup.moshi.FromJson <methods>;
    @com.squareup.moshi.ToJson <methods>;
}
-keep @com.squareup.moshi.JsonClass class * { *; }
-keep class com.example.data.xtream.XtreamProfile { *; }
-keep class com.example.data.xtream.XtreamProfileJsonAdapter { *; }

# Media3 / ExoPlayer
-dontwarn androidx.media3.**
-keepclassmembers class androidx.media3.** { *; }

# OkHttp
-dontwarn okhttp3.**
-dontwarn okio.**
-keepnames class okhttp3.internal.publicsuffix.PublicSuffixDatabase

# Coil
-dontwarn coil.**

# WorkManager workers & update models
-keep class * extends androidx.work.CoroutineWorker { *; }
-keep class com.example.data.update.** { *; }
