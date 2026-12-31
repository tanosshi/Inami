# Only the normal release. The recording that the testers, profiled and perf builds do is always off here, so R8 can
# drop it with every line that feeds it.
-assumevalues class com.tanos.inami.common.diagnostics.PerfDiagnostics {
    boolean getEnabled() return false;
    static boolean enabled return false;
}
-assumevalues class com.tanos.inami.common.diagnostics.TestersBuild {
    boolean getEnabled() return false;
    static boolean enabled return false;
}
-assumevalues class com.tanos.inami.diagnostics.ProfiledDiagnostics {
    boolean getAvailable() return false;
    boolean getTesting() return false;
    static boolean available return false;
}
# Info, warnings and errors stay: "Report a problem" reads them.
-assumenosideeffects class android.util.Log {
    public static int v(...);
    public static int d(...);
}
