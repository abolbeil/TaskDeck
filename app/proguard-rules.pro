# ------------------------------------------------------------------------------
# TaskDeck release hardening rules (R8 full mode, used with proguard-android-optimize.txt)
# ------------------------------------------------------------------------------

# --- Logging hygiene ----------------------------------------------------------
# Strip verbose/debug/info logging entirely from release bytecode so no task
# text, file names or stack traces can ever reach logcat in production.
-assumenosideeffects class android.util.Log {
    public static boolean isLoggable(java.lang.String, int);
    public static int v(...);
    public static int d(...);
    public static int i(...);
    public static java.lang.String getStackTraceString(java.lang.Throwable);
}
# Kotlin's printStackTrace() / println() helpers must not leak either.
-assumenosideeffects class java.lang.Throwable {
    public void printStackTrace();
}

# --- Metadata hygiene ---------------------------------------------------------
# Do not ship source file names or line numbers; obfuscate everything that is
# not reflectively required.
-renamesourcefileattribute ""
-keepattributes !SourceFile,!LineNumberTable,!LocalVariableTable,!LocalVariableTypeTable
-allowaccessmodification
-repackageclasses "td"

# --- Reflection entry points ---------------------------------------------------
# Glance instantiates ActionCallback implementations by class name from the
# PendingIntent; they need their no-arg constructor.
-keep class * implements androidx.glance.appwidget.action.ActionCallback {
    <init>();
}
# WorkManager instantiates workers reflectively (library rules cover this too).
-keep class * extends androidx.work.ListenableWorker {
    <init>(android.content.Context, androidx.work.WorkerParameters);
}
# Room generated database implementation is looked up by name.
-keep class * extends androidx.room.RoomDatabase { <init>(); }

# Enum values are persisted via an explicit stable key, never via name()/ordinal,
# so no additional enum keep rules are needed.
