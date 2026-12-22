package com.fongmi.android.tv.monitoring;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;

import com.fongmi.android.tv.ui.activity.CrashActivity;

import okhttp3.OkHttpClient;
import okhttp3.mockwebserver.MockResponse;
import okhttp3.mockwebserver.MockWebServer;
import okhttp3.mockwebserver.RecordedRequest;

public final class CinemaCrashStoreTest {

    @Rule
    public final TemporaryFolder temp = new TemporaryFolder();

    @Test
    public void saveCrashPersistsStackRecentEventsAndBoundsSizeAndCount() throws Exception {
        File dir = temp.newFolder("crashes");
        List<String> events = new ArrayList<>();
        for (int i = 0; i < 400; i++) {
            events.add("[+" + i + ".000s] ui click item_" + i + " detail=abcdefghijklmnopqrstuvwxyz0123456789");
        }
        StringBuilder hugeStack = new StringBuilder("java.lang.IllegalStateException: boom\n");
        for (int i = 0; i < 500; i++) {
            hugeStack.append("\tat com.fongmi.android.tv.ui.HomeActivity.step").append(i).append("(HomeActivity.java:").append(i).append(")\n");
        }

        File first = CinemaCrashStore.saveCrash(dir, 1_700_000_000_000L, "mobile", "0.2.5", 221030000,
                "sess0001", "brand=Google model=Pixel", "JAVA_CRASH", "IllegalStateException",
                "boom", hugeStack.toString(), events);
        assertNotNull(first);
        byte[] bytes = Files.readAllBytes(first.toPath());
        assertTrue("Crash file must stay bounded under 32 KiB", bytes.length <= CinemaCrashStore.MAX_BYTES_PER_FILE);
        String body = new String(bytes, StandardCharsets.UTF_8);
        assertTrue(body.contains("kind=JAVA_CRASH"));
        assertTrue(body.contains("flavor=mobile"));
        assertTrue(body.contains("session=sess0001"));
        assertTrue(body.contains("IllegalStateException"));
        assertTrue("Most recent event before crash must be preserved", body.contains("item_399"));
        assertEquals("sess0001", CinemaCrashStore.extractSession(body));

        for (int i = 1; i <= 24; i++) {
            assertNotNull(CinemaCrashStore.saveCrash(dir, 1_700_000_000_000L + i * 1000L, "mobile", "0.2.5",
                    221030000, "sess" + i, "model=Pixel", "JAVA_CRASH", "NPE", "n" + i, "trace", Arrays.asList("e" + i)));
        }
        File[] remaining = dir.listFiles((d, name) -> name.startsWith("crash_") && name.endsWith(".log"));
        assertNotNull(remaining);
        assertEquals(CinemaCrashStore.MAX_FILES, remaining.length);
        assertFalse("Oldest crash file should have been evicted", first.exists());
    }

    @Test
    public void hasRecentCrashDetectsWithinWindowAndExpiresOutsideWindow() throws Exception {
        File dir = temp.newFolder("dedup");
        long t0 = 1_700_000_050_000L;
        assertFalse(CinemaCrashStore.hasRecentCrash(dir, t0, 10_000L));
        assertNotNull(CinemaCrashStore.saveCrash(dir, t0, "mobile", "0.2.5", 221030000,
                "abcd1234", "model=Pixel", "JAVA_CRASH", "NPE", "msg", "stack", Arrays.asList("a")));
        assertTrue(CinemaCrashStore.hasRecentCrash(dir, t0 + 4_000L, 10_000L));
        assertFalse(CinemaCrashStore.hasRecentCrash(dir, t0 + 25_000L, 10_000L));
    }

    @Test
    public void drainRetainsPendingCrashesWhileOfflineAndDeletesAfterHttp200() throws Exception {
        File dir = temp.newFolder("drain");
        CinemaCrashStore.saveCrash(dir, 1_700_000_001_000L, "mobile", "0.2.5", 221030000,
                "s1", "model=OnePlus", "JAVA_CRASH", "NPE", "first", "at A.b(A.java:1)", Arrays.asList("[+1.000s] nav resume Home"));
        CinemaCrashStore.saveCrash(dir, 1_700_000_002_000L, "mobile", "0.2.5", 221030000,
                "s2", "model=OnePlus", "NATIVE", "SIGSEGV", "second", "libmpv.so", Arrays.asList("[+2.000s] play play"));

        AtomicInteger attempts = new AtomicInteger();
        boolean offlineResult = CinemaCrashStore.drain(dir, (session, body) -> {
            attempts.incrementAndGet();
            return false;
        });
        assertFalse(offlineResult);
        assertEquals("Stop on first failure while offline", 1, attempts.get());

        try (MockWebServer server = new MockWebServer()) {
            server.enqueue(new MockResponse().setResponseCode(200).setBody("{\"ok\":true}"));
            server.enqueue(new MockResponse().setResponseCode(200).setBody("{\"ok\":true}"));
            server.start();
            String url = server.url("/events").toString();
            OkHttpClient client = new OkHttpClient();

            boolean onlineResult = CinemaCrashStore.drain(dir, (session, body) -> {
                try {
                    int code = CinemaEventUpload.sendTo(client, url, "secret-token", session, "mobile/0.2.5/221030000", body);
                    return code >= 200 && code < 300;
                } catch (Exception e) {
                    return false;
                }
            });
            assertTrue(onlineResult);
            assertEquals(2, server.getRequestCount());

            RecordedRequest req1 = server.takeRequest();
            assertEquals("POST", req1.getMethod());
            assertEquals("/events", req1.getPath());
            assertEquals("Bearer secret-token", req1.getHeader("Authorization"));
            assertEquals("1", req1.getHeader("X-Cinema-Log"));
            assertEquals("s1", req1.getHeader("X-Cinema-Session"));
            assertEquals("mobile/0.2.5/221030000", req1.getHeader("X-Cinema-Version"));
            String req1Body = req1.getBody().readUtf8();
            assertTrue(req1Body.contains("kind=JAVA_CRASH"));
            assertTrue(req1Body.contains("nav resume Home"));

            RecordedRequest req2 = server.takeRequest();
            assertEquals("s2", req2.getHeader("X-Cinema-Session"));
            String req2Body = req2.getBody().readUtf8();
            assertTrue(req2Body.contains("kind=NATIVE"));
            assertTrue(req2Body.contains("libmpv.so"));
        }

        File[] after = dir.listFiles((d, name) -> name.startsWith("crash_") && name.endsWith(".log"));
        assertNotNull(after);
        assertEquals(0, after.length);
    }

    @Test
    public void crashActivitySuppressesNextHomeLoadOnlyWhenLastActivityIsHome() {
        String folderCrashLog = ""
                + "2026-12-22 01:28:11: HomeActivity created\n"
                + "2026-12-22 01:28:11: HomeActivity resumed\n"
                + "2026-12-22 01:29:12: SearchActivity resumed\n"
                + "2026-12-22 01:29:13: FolderActivity destroyed\n\n";
        assertFalse("Crash in FolderActivity must not wipe HomeActivity content on restart",
                CrashActivity.shouldSuppressNextHomeLoad(folderCrashLog));

        String homeCrashLog = ""
                + "2026-12-22 01:28:11: HomeActivity created\n"
                + "2026-12-22 01:28:11: HomeActivity resumed\n";
        assertTrue("Direct HomeActivity crash should still engage one-shot safe mode",
                CrashActivity.shouldSuppressNextHomeLoad(homeCrashLog));

        assertFalse(CrashActivity.shouldSuppressNextHomeLoad(""));
        assertFalse(CrashActivity.shouldSuppressNextHomeLoad(null));
    }

    @Test
    public void eventLogHelpersRedactUrlsAndTokens() {
        assertEquals("https://cdn.example.com:8443",
                CinemaEventLog.safeHost("https://user:secret@cdn.example.com:8443/live/stream.m3u8?token=abc123#frag"));
        assertEquals("http://127.0.0.1:9978",
                CinemaEventLog.safeHost("http://127.0.0.1:9978/proxy?do=quark&cookie=secret"));
        assertEquals("-", CinemaEventLog.safeHost(""));

        String err = CinemaEventLog.safeError(new RuntimeException("GET https://cdn.example.com/a?token=secret failed"));
        assertTrue(err.startsWith("RuntimeException:"));
        assertTrue(err.contains("<url>"));
        assertFalse("Secret query parameter must never leak into logs", err.contains("secret"));
    }
}
