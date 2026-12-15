# Priv.kt reaches Shizuku.newProcess by reflection.
-keep class rikka.shizuku.Shizuku { *; }
-keep class rikka.shizuku.ShizukuRemoteProcess { *; }

# app_process loads the Trackpad helper directly from the APK.
-keep class dev.popcat19.thorutil.trackpad.KeyboardRoute {
    public static void main(java.lang.String[]);
}
-keep class dev.popcat19.thorutil.trackpad.FlatMouseProcess {
    public static void main(java.lang.String[]);
}
