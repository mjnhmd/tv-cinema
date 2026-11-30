package com.fongmi.android.tv.api.rex;

import com.github.catvod.net.OkHttp;

import org.junit.After;
import org.junit.Test;

import java.lang.reflect.Field;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

import okhttp3.OkHttpClient;
import okhttp3.mockwebserver.Dispatcher;
import okhttp3.mockwebserver.MockResponse;
import okhttp3.mockwebserver.MockWebServer;
import okhttp3.mockwebserver.RecordedRequest;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

public class RexNowManifestCoalesceTest {

    @After
    public void tearDown() {
        RexNowClient.clearCache();
    }

    @Test(timeout = 10_000)
    public void coalescesThreeConcurrentRegionalManifestFetchesAndCachesResult() throws Exception {
        CountDownLatch entered = new CountDownLatch(1);
        CountDownLatch release = new CountDownLatch(1);
        MockWebServer server = new MockWebServer();
        server.setDispatcher(new Dispatcher() {
            @Override
            public MockResponse dispatch(RecordedRequest request) throws InterruptedException {
                entered.countDown();
                release.await(5, TimeUnit.SECONDS);
                return new MockResponse().setResponseCode(200).setBody("{\"schemaVersion\":1,\"date\":\"20261130\"}");
            }
        });
        server.start();
        OkHttpClient client = new OkHttpClient.Builder().build();
        Field okField = OkHttp.class.getDeclaredField("client");
        okField.setAccessible(true);
        Object oldClient = okField.get(OkHttp.get());
        try {
            okField.set(OkHttp.get(), client);
            String url = server.url("/regional-tv/latest.json").toString();
            CountDownLatch done = new CountDownLatch(3);
            List<String> bodies = new CopyOnWriteArrayList<>();

            RexNowClient.BodyListener listener = new RexNowClient.BodyListener() {
                @Override public void onBody(String body) { bodies.add(body); done.countDown(); }
                @Override public void onError(Exception e) { done.countDown(); }
            };

            RexNowClient.fetchRegionalManifest(url, "cn", listener);
            assertTrue(entered.await(3, TimeUnit.SECONDS));
            RexNowClient.fetchRegionalManifest(url, "kr", listener);
            RexNowClient.fetchRegionalManifest(url, "variety", listener);
            release.countDown();

            assertTrue(done.await(3, TimeUnit.SECONDS));
            assertEquals(3, bodies.size());
            assertEquals(1, server.getRequestCount());

            // 4th call hits the 30-minute manifest cache without network I/O.
            CountDownLatch cached = new CountDownLatch(1);
            RexNowClient.fetchRegionalManifest(url, "again", new RexNowClient.BodyListener() {
                @Override public void onBody(String body) { cached.countDown(); }
                @Override public void onError(Exception e) { }
            });
            assertTrue(cached.await(3, TimeUnit.SECONDS));
            assertEquals(1, server.getRequestCount());
        } finally {
            release.countDown();
            RexNowClient.clearCache();
            okField.set(OkHttp.get(), oldClient);
            client.dispatcher().executorService().shutdownNow();
            client.connectionPool().evictAll();
            server.shutdown();
        }
    }
}
