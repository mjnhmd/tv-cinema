package com.fongmi.android.tv.monitoring;

import android.content.Context;
import android.os.Build;
import android.util.Log;

import com.fongmi.android.tv.BuildConfig;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.RandomAccessFile;
import java.nio.channels.FileChannel;
import java.nio.channels.FileLock;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Comparator;
import java.util.Date;
import java.util.List;
import java.util.Locale;
import java.util.UUID;

/**
 * Bounded on-disk queue of crash reports waiting to be uploaded to the LAN NAS sink.
 *
 * <p>Phones often crash while away from home Wi-Fi where the LAN sink is unreachable. Persisting a
 * compact crash + recent-events record in app-private storage guarantees that crashes survive both
 * process death and offline periods, and are drained automatically once the device reconnects.
 */
public final class CinemaCrashStore {

    private static final String TAG = "CinemaCrashStore";
    private static final String DIR_NAME = "cinema_pending_crashes";
    private static final String PREFIX = "crash_";
    private static final String SUFFIX = ".log";
    private static final String LOCK_NAME = ".upload.lock";
    static final int MAX_FILES = 20;
    static final int MAX_BYTES_PER_FILE = 32 * 1024;
    static final int MAX_STACK_CHARS = 16 * 1024;

    public interface CrashSender {
        boolean send(String session, String body);
    }

    private CinemaCrashStore() {}

    static File directory(Context context) {
        return new File(context.getApplicationContext().getFilesDir(), DIR_NAME);
    }

    public static File saveCrash(Context context, String kind, String errorType, String errorMessage,
                                 String stackTrace, List<String> recentEvents) {
        if (context == null) return null;
        String device = CinemaDeviceInfo.line();
        if ("pending".equals(device)) {
            device = "brand=" + Build.BRAND + " model=" + Build.MODEL
                    + " sdk=" + Build.VERSION.SDK_INT + "(" + Build.VERSION.RELEASE + ")";
        }
        return saveCrash(
                directory(context),
                System.currentTimeMillis(),
                BuildConfig.FLAVOR_mode,
                BuildConfig.VERSION_NAME,
                BuildConfig.VERSION_CODE,
                CinemaEventLog.session(),
                device,
                kind,
                errorType,
                errorMessage,
                stackTrace,
                recentEvents
        );
    }

    static File saveCrash(File dir, long nowMs, String flavor, String versionName, int versionCode,
                          String session, String device, String kind, String errorType,
                          String errorMessage, String stackTrace, List<String> recentEvents) {
        try {
            if (!dir.exists() && !dir.mkdirs()) return null;
            String body = formatPayload(nowMs, flavor, versionName, versionCode, session, device,
                    kind, errorType, errorMessage, stackTrace, recentEvents);
            String token = UUID.randomUUID().toString().substring(0, 8);
            String baseName = String.format(Locale.US, "%s%013d_%s%s", PREFIX, nowMs, token, SUFFIX);
            File temp = new File(dir, baseName + ".tmp");
            File target = new File(dir, baseName);
            try (FileOutputStream out = new FileOutputStream(temp)) {
                out.write(body.getBytes(StandardCharsets.UTF_8));
                out.getFD().sync();
            }
            if (!temp.renameTo(target)) {
                temp.delete();
                return null;
            }
            prune(dir);
            return target;
        } catch (IOException | RuntimeException e) {
            Log.w(TAG, "save crash failed: " + e);
            return null;
        }
    }

    public static boolean hasRecentCrash(Context context, long windowMs) {
        if (context == null) return false;
        return hasRecentCrash(directory(context), System.currentTimeMillis(), windowMs);
    }

    static boolean hasRecentCrash(File dir, long nowMs, long windowMs) {
        for (File file : listCrashFiles(dir)) {
            long ts = parseTimestamp(file.getName(), file.lastModified());
            if (Math.abs(nowMs - ts) <= windowMs) return true;
        }
        return false;
    }

    public static int pendingCount(Context context) {
        if (context == null) return 0;
        return listCrashFiles(directory(context)).size();
    }

    public static boolean drain(Context context, CrashSender sender) {
        if (context == null || sender == null) return false;
        return drain(directory(context), sender);
    }

    static boolean drain(File dir, CrashSender sender) {
        List<File> pending = listCrashFiles(dir);
        if (pending.isEmpty()) return true;
        if (!dir.exists() && !dir.mkdirs()) return false;
        File lockFile = new File(dir, LOCK_NAME);
        try (RandomAccessFile raf = new RandomAccessFile(lockFile, "rw");
             FileChannel channel = raf.getChannel()) {
            FileLock lock = channel.tryLock();
            if (lock == null) return false;
            try {
                for (File file : listCrashFiles(dir)) {
                    String body = new String(Files.readAllBytes(file.toPath()), StandardCharsets.UTF_8);
                    if (body.trim().isEmpty()) {
                        file.delete();
                        continue;
                    }
                    String session = extractSession(body);
                    if (!sender.send(session, body)) return false;
                    file.delete();
                }
                return true;
            } finally {
                lock.release();
            }
        } catch (IOException | RuntimeException e) {
            Log.w(TAG, "drain pending crashes failed: " + e);
            return false;
        }
    }

    static String formatPayload(long nowMs, String flavor, String versionName, int versionCode,
                                String session, String device, String kind, String errorType,
                                String errorMessage, String stackTrace, List<String> recentEvents) {
        String safeKind = sanitizeSingleLine(kind, "CRASH");
        String safeFlavor = sanitizeSingleLine(flavor, "unknown");
        String safeVersion = sanitizeSingleLine(versionName, "0") + "/" + versionCode;
        String safeSession = sanitizeSingleLine(session, "-");
        String timestamp = new SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss.SSSZ", Locale.US).format(new Date(nowMs));

        StringBuilder head = new StringBuilder(2048);
        head.append("[crash] ===== BEGIN CRASH kind=").append(safeKind)
                .append(" time=").append(timestamp)
                .append(" flavor=").append(safeFlavor)
                .append(" version=").append(safeVersion)
                .append(" session=").append(safeSession)
                .append(" =====\n");
        head.append("[crash] device: ").append(sanitizeSingleLine(device, "unknown")).append('\n');
        if (errorType != null && !errorType.trim().isEmpty()) {
            head.append("[crash] type: ").append(sanitizeSingleLine(errorType, "")).append('\n');
        }
        if (errorMessage != null && !errorMessage.trim().isEmpty()) {
            head.append("[crash] message: ").append(sanitizeSingleLine(errorMessage, "")).append('\n');
        }
        if (stackTrace != null && !stackTrace.trim().isEmpty()) {
            String trimmedStack = stackTrace.length() > MAX_STACK_CHARS
                    ? stackTrace.substring(0, MAX_STACK_CHARS) + "\n... (stack truncated)"
                    : stackTrace;
            for (String line : trimmedStack.split("\r?\n")) {
                if (line.trim().isEmpty()) continue;
                head.append("[crash] ").append(line).append('\n');
            }
        }

        String footer = "[crash] ===== END CRASH =====\n";
        int headBytes = head.toString().getBytes(StandardCharsets.UTF_8).length;
        int footerBytes = footer.getBytes(StandardCharsets.UTF_8).length;
        int remaining = MAX_BYTES_PER_FILE - headBytes - footerBytes;

        StringBuilder eventsBlock = new StringBuilder();
        if (remaining > 128 && recentEvents != null && !recentEvents.isEmpty()) {
            List<String> selected = new ArrayList<>();
            int used = 64;
            for (int i = recentEvents.size() - 1; i >= 0; i--) {
                String eventLine = "[crash-ctx] " + sanitizeSingleLine(recentEvents.get(i), "") + "\n";
                int size = eventLine.getBytes(StandardCharsets.UTF_8).length;
                if (used + size > remaining) break;
                used += size;
                selected.add(eventLine);
            }
            if (!selected.isEmpty()) {
                Collections.reverse(selected);
                eventsBlock.append("[crash] --- recent events (").append(selected.size()).append(") ---\n");
                for (String eventLine : selected) eventsBlock.append(eventLine);
            }
        }

        String combined = head.toString() + eventsBlock + footer;
        byte[] bytes = combined.getBytes(StandardCharsets.UTF_8);
        if (bytes.length <= MAX_BYTES_PER_FILE) return combined;
        return new String(bytes, 0, MAX_BYTES_PER_FILE, StandardCharsets.UTF_8);
    }

    private static List<File> listCrashFiles(File dir) {
        if (dir == null || !dir.isDirectory()) return Collections.emptyList();
        File[] files = dir.listFiles((d, name) -> name.startsWith(PREFIX) && name.endsWith(SUFFIX));
        if (files == null || files.length == 0) return Collections.emptyList();
        Arrays.sort(files, Comparator.comparing(File::getName));
        return Arrays.asList(files);
    }

    private static void prune(File dir) {
        List<File> files = listCrashFiles(dir);
        int excess = files.size() - MAX_FILES;
        for (int i = 0; i < excess; i++) files.get(i).delete();
    }

    private static long parseTimestamp(String name, long fallback) {
        if (!name.startsWith(PREFIX)) return fallback;
        int sep = name.indexOf('_', PREFIX.length());
        if (sep <= PREFIX.length()) return fallback;
        try {
            return Long.parseLong(name.substring(PREFIX.length(), sep));
        } catch (NumberFormatException ignored) {
            return fallback;
        }
    }

    static String extractSession(String body) {
        int idx = body.indexOf("session=");
        if (idx < 0) return "crash";
        int start = idx + "session=".length();
        int end = start;
        while (end < body.length() && !Character.isWhitespace(body.charAt(end))) end++;
        String value = body.substring(start, end).trim();
        return value.isEmpty() ? "crash" : value;
    }

    private static String sanitizeSingleLine(String value, String fallback) {
        if (value == null) return fallback;
        String clean = value.replace('\n', ' ').replace('\r', ' ').trim();
        return clean.isEmpty() ? fallback : clean;
    }
}
