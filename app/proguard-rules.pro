# Shizuku Binder and AIDL interfaces (accessed via reflection in EnhancedStatsProvider)
-keep class rikka.shizuku.** { *; }
-keep class moe.shizuku.** { *; }
-dontwarn rikka.shizuku.**
-dontwarn moe.shizuku.**

# Room database entities
-keep class uwu.vyto4ka.vyttery.data.db.** { *; }

# Domain enums persisted by name in Room and DataStore Preferences
-keep class uwu.vyto4ka.vyttery.domain.model.** { *; }
-keepclassmembers enum uwu.vyto4ka.vyttery.domain.model.** {
    public static **[] values();
    public static ** valueOf(java.lang.String);
}
