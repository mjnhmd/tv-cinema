package com.fongmi.android.tv.monitoring;

import android.content.Context;
import android.os.Process;

import com.fongmi.android.tv.App;
import com.fongmi.android.tv.BuildConfig;
import com.github.catvod.net.OkHttp;

import java.io.IOException;
import java.util.List;
import java.util.concurrent.Executors;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

import okhttp3.MediaType;
import okhttp3.OkHttpClient;
import okhttp3.Request;
import okhttp3.RequestBody;
import okhttp3.Response;

/**
 * Batched sink for the event log and pending crash records: one POST per {@link #PERIOD_MS}
 * carrying only the lines recorded since the last success, plus immediate flushes on foreground/
 * background transitions and from {@code CrashActivity} after an uncaught exception.
 *
 * <p>Off by default: it only runs when {@code CINEMA_LOG_UPLOAD_URL} was baked in at build time
 * from {@code local.properties} or the environment, so neither the address nor the token lives in
 * the repository.
 */
public final class CinemaEventUpload {

    private static final long PERIOD_MS = 10_000L;
    private static final long TIMEOUT_MS = 10_000L;
    private static final int MAX_BATCH = 400;
    private static final MediaType TEXT = MediaType.parse("text/plain; charset=utf-8");
    private static final AtomicInteger cursor = new AtomicInteger();
    private static ScheduledExecutorService worker;
    private static volatile Context appContext;
    private static volatile OkHttpClient client;

    private CinemaEventUpload() {}

    public static boolean configured() {
        return !BuildConfig.CINEMA_LOG_UPLOAD_URL.isEmpty();
    }

    /** Starts the batch timer using {@link App#get()}; no-op unless configured at build time. */
    public static synchronized void start() {
        start(App.get());
    }

    /** Starts the batch timer in the main process and drains any pending crashes. */
    public static synchronized void start(Context context) {
        if (context != null) appContext = context.getApplicationContext();
        if (!configured() || worker != null) return;
        if (appContext != null && !CinemaMonitoring.isMainProcess(appContext)) return;
        worker = Executors.newSingleThreadScheduledExecutor(runnable -> {
            Thread thread = new Thread(runnable, "cinema-upload");
            thread.setDaemon(true);
            return thread;
        });
        worker.execute(() -> drainPendingCrashes(appContext));
        worker.scheduleWithFixedDelay(() -> flush(false), PERIOD_MS, PERIOD_MS, TimeUnit.MILLISECONDS);
        CinemaEventLog.event("log", "sink", "batch " + PERIOD_MS + "ms url=" + BuildConfig.CINEMA_LOG_UPLOAD_URL);
    }

    /** Pushes pending crashes and buffered events asynchronously. */
    public static void flushNow(boolean force) {
        ScheduledExecutorService executor = worker;
        if (executor == null) return;
        try {
            executor.execute(() -> flush(force));
        } catch (RejectedExecutionException ignored) {
        }
    }

    /**
     * One-shot async drain safe to call from {@code CrashActivity} in {@code :error_activity}
     * without starting the periodic main-process upload timer.
     */
    public static void uploadPendingCrashesAsync(Context context) {
        if (!configured() || context == null) return;
        Context app = context.getApplicationContext();
        Thread thread = new Thread(() -> {
            Process.setThreadPriority(Process.THREAD_PRIORITY_BACKGROUND);
            drainPendingCrashes(app);
        }, "cinema-crash-upload");
        thread.setDaemon(true);
        thread.start();
    }

    /** Blocking flush for manual diagnostic upload; must be called off the UI thread. */
    public static boolean flushSync(Context context) {
        if (!configured()) return false;
        Context target = context != null ? context.getApplicationContext() : appContext;
        boolean crashesOk = target == null || drainPendingCrashes(target);
        boolean eventsOk = true;
        for (int i = 0; i < 6; i++) {
            if (!flushEvents(true)) {
                eventsOk = false;
                break;
            }
            if (CinemaEventLog.total() <= cursor.get()) break;
        }
        return crashesOk && eventsOk;
    }

    private static void flush(boolean force) {
        if (!configured()) return;
        Process.setThreadPriority(Process.THREAD_PRIORITY_BACKGROUND);
        Context target = appContext;
        if (target != null) drainPendingCrashes(target);
        flushEvents(force);
    }

    private static boolean drainPendingCrashes(Context context) {
        if (!configured() || context == null) return true;
        return CinemaCrashStore.drain(context, (session, body) -> {
            try {
                int code = send(session, body);
                return code >= 200 && code < 300;
            } catch (IOException | RuntimeException e) {
                return false;
            }
        });
    }

    private static boolean flushEvents(boolean force) {
        if (!configured()) return false;
        int from = cursor.get();
        int first = CinemaEventLog.firstAvailable();
        if (from < first) {
            int lost = first - from;
            from = first;
            cursor.set(from);
            CinemaEventLog.event("log", "gap", "lost=" + lost);
        }
        if (!force && CinemaEventLog.total() <= from) return true;
        List<String> lines = CinemaEventLog.since(from);
        if (lines.isEmpty()) return true;
        if (lines.size() > MAX_BATCH) lines = lines.subList(0, MAX_BATCH);
        try {
            int code = send(CinemaEventLog.session(), String.join("\n", lines));
            if (code >= 200 && code < 300) {
                cursor.set(from + lines.size());
                return true;
            } else if (code == 401 || code == 403) {
                CinemaEventLog.event("log", "upload fail", "code=" + code + " token");
            } else {
                CinemaEventLog.event("log", "upload fail", "code=" + code + " lines=" + lines.size());
            }
            return false;
        } catch (IOException | RuntimeException e) {
            CinemaEventLog.event("log", "upload fail", e.getClass().getSimpleName());
            return false;
        }
    }

    private static int send(String session, String body) throws IOException {
        return sendTo(client(), BuildConfig.CINEMA_LOG_UPLOAD_URL, BuildConfig.CINEMA_LOG_TOKEN,
                session, versionHeader(), body);
    }

    static String versionHeader() {
        return BuildConfig.FLAVOR_mode + "/" + BuildConfig.VERSION_NAME + "/" + BuildConfig.VERSION_CODE;
    }

    static int sendTo(OkHttpClient httpClient, String url, String token,
                      String session, String version, String body) throws IOException {
        Request.Builder builder = new Request.Builder()
                .url(url)
                .header("X-Cinema-Log", "1")
                .header("X-Cinema-Session", session == null || session.isEmpty() ? "-" : session)
                .header("X-Cinema-Version", version == null || version.isEmpty() ? "unknown" : version)
                .post(RequestBody.create(body, TEXT));
        if (token != null && !token.isEmpty()) {
            builder.header("Authorization", "Bearer " + token);
        }
        try (Response response = httpClient.newCall(builder.build()).execute()) {
            return response.code();
        }
    }

    private static OkHttpClient client() {
        OkHttpClient value = client;
        if (value == null) {
            value = OkHttp.client(TIMEOUT_MS);
            client = value;
        }
        return value;
    }
}
