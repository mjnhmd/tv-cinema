package com.fongmi.android.tv.monitoring;

import android.app.Activity;
import android.content.Context;
import android.os.Build;
import android.os.SystemClock;
import android.util.Log;

import com.fongmi.android.tv.BuildConfig;
import com.tencent.bugly.CrashModule;
import com.tencent.bugly.crashreport.BuglyLog;
import com.tencent.bugly.crashreport.CrashReport;

import java.io.FileInputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.function.BiConsumer;

public final class CinemaMonitoring {
    private static final String APP_ID = BuildConfig.CINEMA_BUGLY_APP_ID;
    private static final String TAG = "CinemaPerf";
    private static final String EVENT_LOG_TAG = "CinemaEvent";
    private static final String PRODUCT_PACKAGE = "com.mjnhmd.tvcinema";
    private static final int BUGLY_EXTRA_EVENTS = 200;
    private static final int BUGLY_EXTRA_BYTES_LIMIT = 24 * 1024;
    private static final ExecutorService REPORTS = Executors.newSingleThreadExecutor(runnable -> {
        Thread thread = new Thread(runnable, "cinema-incident");
        thread.setDaemon(true);
        return thread;
    });
    private static CinemaIncidentGate gate = new CinemaIncidentGate();
    private static volatile BiConsumer<String, StackTraceElement[]> testSink;
    private static volatile boolean buglyStarted;
    private static CinemaUiWatchdog uiWatchdog;

    public static final class UploadResult {
        public final boolean buglySent;
        public final boolean nasConfigured;
        public final boolean nasSent;

        UploadResult(boolean buglySent, boolean nasConfigured, boolean nasSent) {
            this.buglySent = buglySent;
            this.nasConfigured = nasConfigured;
            this.nasSent = nasSent;
        }
    }

    private CinemaMonitoring() {}

    public static void start(Context context) {
        if (!isMainProcess(context) || APP_ID.isBlank()) return;
        if (PRODUCT_PACKAGE.equals(BuildConfig.APPLICATION_ID)) {
            Context appContext = context.getApplicationContext();
            CrashReport.setCollectPrivacyInfo(appContext, true);
            CrashReport.setDeviceModel(appContext, Build.MODEL);
            CrashReport.UserStrategy strategy = new CrashReport.UserStrategy(appContext);
            strategy.setAppChannel(BuildConfig.FLAVOR_mode);
            strategy.setAppVersion(BuildConfig.VERSION_NAME);
            strategy.setUploadProcess(true);
            strategy.setBuglyLogUpload(true);
            strategy.setCrashHandleCallback(new CrashReport.CrashHandleCallback() {
                @Override
                public Map<String, String> onCrashHandleStart(int crashType, String errorType,
                                                              String errorMessage, String errorStack) {
                    if (crashType != CRASHTYPE_JAVA_CATCH) {
                        CinemaCrashStore.saveCrash(appContext, crashKindName(crashType), errorType,
                                errorMessage, errorStack, CinemaEventLog.tail(150));
                    }
                    return buildCrashUserData();
                }

                @Override
                public byte[] onCrashHandleStart2GetExtraDatas(int crashType, String errorType,
                                                               String errorMessage, String errorStack) {
                    String report = CinemaEventLog.tailReport(BUGLY_EXTRA_EVENTS, BUGLY_EXTRA_BYTES_LIMIT);
                    return report.getBytes(StandardCharsets.UTF_8);
                }
            });
            CrashReport.initCrashReport(appContext, APP_ID, BuildConfig.DEBUG, strategy);
            buglyStarted = true;
            try {
                CrashReport.putUserData(appContext, "flavor", BuildConfig.FLAVOR_mode);
                CrashReport.putUserData(appContext, "versionCode", String.valueOf(BuildConfig.VERSION_CODE));
                CrashReport.putUserData(appContext, "session", CinemaEventLog.session());
            } catch (RuntimeException | LinkageError ignored) { }
        }
        try { uiWatchdog = new CinemaUiWatchdog(); }
        catch (RuntimeException | LinkageError failure) { Log.w(TAG, "ui monitoring unavailable"); }
    }

    public static void onResumed(Activity activity) {
        if (uiWatchdog != null) uiWatchdog.resume(activity);
    }

    public static void onPaused(Activity activity) {
        if (uiWatchdog != null) uiWatchdog.pause(activity);
    }

    static void recordEvent(String line) {
        if (!buglyStarted || line == null || line.isEmpty()) return;
        if (!PRODUCT_PACKAGE.equals(BuildConfig.APPLICATION_ID)) return;
        try { BuglyLog.i(EVENT_LOG_TAG, line); }
        catch (RuntimeException | LinkageError ignored) { }
    }

    public static void breadcrumb(String kind, long durationMs, String detail) {
        String message = message(kind, durationMs, detail);
        Log.i(TAG, message);
        if (buglyStarted && PRODUCT_PACKAGE.equals(BuildConfig.APPLICATION_ID)) {
            try { BuglyLog.i(TAG, message); }
            catch (RuntimeException | LinkageError ignored) { }
        }
    }

    public static void incident(String kind, long durationMs, String detail, StackTraceElement[] stack) {
        BiConsumer<String, StackTraceElement[]> observer = testSink;
        if (observer == null && (!PRODUCT_PACKAGE.equals(BuildConfig.APPLICATION_ID) || APP_ID.isBlank())) return;
        if (!gate.acquire(kind, SystemClock.elapsedRealtime())) return;
        String message = message(kind, durationMs, detail);
        REPORTS.execute(() -> {
            if (observer != null) {
                observer.accept(message, stack);
                return;
            }
            if (!CrashModule.getInstance().hasInitialized()) return;
            try {
                BuglyLog.w(TAG, message);
                CinemaPerformanceIncident incident = new CinemaPerformanceIncident(message);
                if (stack != null && stack.length > 0) incident.setStackTrace(stack);
                Thread reportThread = stack == null ? Thread.currentThread() : android.os.Looper.getMainLooper().getThread();
                CrashReport.postCatchedException(incident, reportThread);
            } catch (RuntimeException | LinkageError ignored) {
                Log.w(TAG, "incident submission unavailable");
            }
        });
    }

    static void setTestSink(BiConsumer<String, StackTraceElement[]> observer) {
        if (!BuildConfig.DEBUG) throw new IllegalStateException("Test sink is available only in debug builds");
        gate = new CinemaIncidentGate();
        testSink = observer;
    }

    private static String message(String kind, long durationMs, String detail) {
        String safe = detail == null ? "" : detail.replaceAll("[^A-Za-z0-9_.=,:+ -]", "_");
        if (safe.length() > 320) safe = safe.substring(0, 320);
        return "event=" + kind + " duration_ms=" + Math.max(0, durationMs) + " " + safe;
    }

    private static final class CinemaPerformanceIncident extends RuntimeException {
        CinemaPerformanceIncident(String message) { super(message); }
    }

    private static final class CinemaDiagnosticReport extends RuntimeException {
        CinemaDiagnosticReport(String message) { super(message); }
    }

    public static boolean reportPlaybackProblem(Context context) {
        UploadResult result = uploadDiagnosticLogs(context);
        return result.buglySent || result.nasSent;
    }

    /**
     * Uploads buffered diagnostic logs to both Bugly and the configured LAN NAS sink.
     * Must be invoked on a background thread because the NAS flush performs blocking HTTP I/O.
     */
    public static UploadResult uploadDiagnosticLogs(Context context) {
        CinemaEventLog.event("diag", "manual upload", "flavor=" + BuildConfig.FLAVOR_mode);
        boolean buglySent = false;
        if (context != null && isMainProcess(context) && !APP_ID.isBlank()
                && PRODUCT_PACKAGE.equals(BuildConfig.APPLICATION_ID)
                && CrashModule.getInstance().hasInitialized()) {
            try {
                Context appContext = context.getApplicationContext();
                String device = CinemaDeviceInfo.line();
                if (device.length() > 190) device = device.substring(0, 190);
                CrashReport.putUserData(appContext, "device", device);
                BuglyLog.w(TAG, "manual diagnostic upload events=" + CinemaEventLog.size());
                String summary = "Manual diagnostic log upload flavor=" + BuildConfig.FLAVOR_mode
                        + " version=" + BuildConfig.VERSION_NAME + "/" + BuildConfig.VERSION_CODE
                        + " session=" + CinemaEventLog.session()
                        + " events=" + CinemaEventLog.size();
                CrashReport.postCatchedException(new CinemaDiagnosticReport(summary));
                buglySent = true;
            } catch (RuntimeException | LinkageError ignored) {
                buglySent = false;
            }
        }
        boolean nasConfigured = CinemaEventUpload.configured();
        boolean nasSent = nasConfigured && CinemaEventUpload.flushSync(context);
        return new UploadResult(buglySent, nasConfigured, nasSent);
    }

    private static Map<String, String> buildCrashUserData() {
        Map<String, String> data = new LinkedHashMap<>();
        data.put("flavor", BuildConfig.FLAVOR_mode);
        data.put("versionCode", String.valueOf(BuildConfig.VERSION_CODE));
        data.put("session", CinemaEventLog.session());
        data.put("device", CinemaDeviceInfo.line());
        data.put("eventCount", String.valueOf(CinemaEventLog.size()));
        String recent = CinemaEventLog.tailText(40, 6_000);
        if (!recent.isEmpty()) data.put("recentEvents", recent);
        return data;
    }

    private static String crashKindName(int crashType) {
        return switch (crashType) {
            case CrashReport.CrashHandleCallback.CRASHTYPE_JAVA_CRASH -> "JAVA_CRASH";
            case CrashReport.CrashHandleCallback.CRASHTYPE_JAVA_CATCH -> "JAVA_CATCH";
            case CrashReport.CrashHandleCallback.CRASHTYPE_NATIVE -> "NATIVE";
            case CrashReport.CrashHandleCallback.CRASHTYPE_ANR -> "ANR";
            case CrashReport.CrashHandleCallback.CRASHTYPE_BLOCK -> "BLOCK";
            default -> "CRASH_" + crashType;
        };
    }

    public static boolean isMainProcess(Context context) {
        if (context == null) return false;
        String processName = Build.VERSION.SDK_INT >= Build.VERSION_CODES.P
                ? android.app.Application.getProcessName() : readProcessName();
        String packageName = context.getApplicationInfo().processName;
        return packageName != null && packageName.equals(processName);
    }

    private static String readProcessName() {
        try (FileInputStream input = new FileInputStream("/proc/self/cmdline")) {
            byte[] bytes = new byte[256];
            int length = input.read(bytes);
            if (length <= 0) return "";
            int end = 0;
            while (end < length && bytes[end] != 0) end++;
            return new String(bytes, 0, end, StandardCharsets.UTF_8);
        } catch (IOException | SecurityException ignored) {
            return "";
        }
    }
}
