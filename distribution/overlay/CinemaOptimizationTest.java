package com.fongmi.android.tv.utils;

import com.fongmi.android.tv.bean.History;
import com.fongmi.android.tv.bean.Site;
import com.fongmi.android.tv.bean.Vod;
import com.fongmi.android.tv.monitoring.CinemaNetworkTrace;
import com.fongmi.android.tv.source.PosterSourceResults;
import com.fongmi.android.tv.source.SearchRelevance;
import com.github.catvod.bean.Proxy;
import com.github.catvod.net.OkHttp;
import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonParser;
import com.google.gson.TypeAdapter;
import com.google.gson.TypeAdapterFactory;
import com.google.gson.reflect.TypeToken;

import org.junit.After;
import org.junit.Test;

import java.lang.reflect.Field;
import java.util.List;
import java.util.Set;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

import okhttp3.HttpUrl;
import okhttp3.OkHttpClient;
import okhttp3.Request;
import okhttp3.mockwebserver.Dispatcher;
import okhttp3.mockwebserver.MockResponse;
import okhttp3.mockwebserver.MockWebServer;
import okhttp3.mockwebserver.RecordedRequest;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

public class CinemaOptimizationTest {

    @After
    public void tearDown() {
        TmdbSearchCache.clear();
    }

    @Test(timeout = 10_000)
    public void tmdbSearchCacheCoalescesConcurrentRequestsAndCachesEmptyResults() throws Exception {
        CountDownLatch entered = new CountDownLatch(1);
        CountDownLatch release = new CountDownLatch(1);
        MockWebServer server = new MockWebServer();
        server.setDispatcher(new Dispatcher() {
            @Override
            public MockResponse dispatch(RecordedRequest request) throws InterruptedException {
                entered.countDown();
                release.await(5, TimeUnit.SECONDS);
                return new MockResponse().setResponseCode(200).setBody("{\"results\":[]}");
            }
        });
        server.start();
        OkHttpClient client = new OkHttpClient.Builder().build();
        Field tmdbField = TmdbNetwork.class.getDeclaredField("client");
        tmdbField.setAccessible(true);
        Object oldClient = tmdbField.get(null);
        Field okField = OkHttp.class.getDeclaredField("client");
        okField.setAccessible(true);
        Object oldOkClient = okField.get(OkHttp.get());
        try {
            tmdbField.set(null, client);
            okField.set(OkHttp.get(), client);
            HttpUrl url = server.url("/3/search/tv?query=test&language=zh-CN");
            CountDownLatch done = new CountDownLatch(2);
            List<String> bodies = new CopyOnWriteArrayList<>();

            TmdbSearchCache.Listener listener = new TmdbSearchCache.Listener() {
                @Override public void onBody(String body) { bodies.add(body); done.countDown(); }
                @Override public void onError(Exception error) { done.countDown(); }
            };

            TmdbSearchCache.fetch(url, "logo", listener);
            assertTrue(entered.await(3, TimeUnit.SECONDS));
            TmdbSearchCache.fetch(url, "rating", listener);
            release.countDown();

            assertTrue(done.await(3, TimeUnit.SECONDS));
            assertEquals(2, bodies.size());
            assertEquals("{\"results\":[]}", bodies.get(0));
            assertEquals(1, server.getRequestCount());

            // Subsequent fetch hits the in-memory cache even for empty results.
            AtomicInteger cachedHits = new AtomicInteger();
            TmdbSearchCache.fetch(url, "repeat", new TmdbSearchCache.Listener() {
                @Override public void onBody(String body) { cachedHits.incrementAndGet(); }
                @Override public void onError(Exception error) { }
            });
            assertEquals(1, cachedHits.get());
            assertEquals(1, server.getRequestCount());
        } finally {
            release.countDown();
            TmdbSearchCache.clear();
            tmdbField.set(null, oldClient);
            okField.set(OkHttp.get(), oldOkClient);
            client.dispatcher().executorService().shutdownNow();
            client.connectionPool().evictAll();
            server.shutdown();
        }
    }

    @Test(timeout = 10_000)
    public void tmdbSearchCacheCancelSingleWaiterKeepsSharedCallAlive() throws Exception {
        CountDownLatch entered = new CountDownLatch(1);
        CountDownLatch release = new CountDownLatch(1);
        MockWebServer server = new MockWebServer();
        server.setDispatcher(new Dispatcher() {
            @Override
            public MockResponse dispatch(RecordedRequest request) throws InterruptedException {
                entered.countDown();
                release.await(5, TimeUnit.SECONDS);
                return new MockResponse().setResponseCode(200).setBody("{\"results\":[{\"id\":42}]}");
            }
        });
        server.start();
        OkHttpClient client = new OkHttpClient.Builder().build();
        Field tmdbField = TmdbNetwork.class.getDeclaredField("client");
        tmdbField.setAccessible(true);
        Object oldClient = tmdbField.get(null);
        Field okField = OkHttp.class.getDeclaredField("client");
        okField.setAccessible(true);
        Object oldOkClient = okField.get(OkHttp.get());
        try {
            tmdbField.set(null, client);
            okField.set(OkHttp.get(), client);
            HttpUrl url = server.url("/3/search/movie?query=shared");
            AtomicInteger cancelledHits = new AtomicInteger();
            CountDownLatch activeDone = new CountDownLatch(1);

            TmdbSearchCache.fetch(url, "rating", new TmdbSearchCache.Listener() {
                @Override public void onBody(String body) { cancelledHits.incrementAndGet(); }
                @Override public void onError(Exception error) { cancelledHits.incrementAndGet(); }
            });
            assertTrue(entered.await(3, TimeUnit.SECONDS));
            TmdbSearchCache.fetch(url, "logo", new TmdbSearchCache.Listener() {
                @Override public void onBody(String body) { activeDone.countDown(); }
                @Override public void onError(Exception error) { }
            });

            TmdbSearchCache.cancel("rating");
            release.countDown();

            assertTrue(activeDone.await(3, TimeUnit.SECONDS));
            assertEquals(0, cancelledHits.get());
            assertEquals(1, server.getRequestCount());
        } finally {
            release.countDown();
            TmdbSearchCache.clear();
            tmdbField.set(null, oldClient);
            okField.set(OkHttp.get(), oldOkClient);
            client.dispatcher().executorService().shutdownNow();
            client.connectionPool().evictAll();
            server.shutdown();
        }
    }

    @Test
    public void historyIsSameContentDetectsEpisodeFlagAndProgressChanges() {
        History a = new History();
        a.setKey("site@@@1@@@0");
        a.setVodName("今天是太阳雨");
        a.setVodPic("pic");
        a.setVodRemarks("S01E17");
        a.setVodFlag("夸父原2");
        a.setPosition(100_000);
        a.setDuration(2_700_000);
        a.setCreateTime(1000L);

        History b = a.copy();
        assertTrue(a.isSameContent(b));

        b.setVodRemarks("S01E20");
        assertFalse(a.isSameContent(b));

        b = a.copy();
        b.setVodFlag("夸父智2");
        assertFalse(a.isSameContent(b));

        b = a.copy();
        b.setPosition(200_000);
        assertFalse(a.isSameContent(b));

        b = a.copy();
        b.setDuration(2_800_000);
        assertFalse(a.isSameContent(b));
    }

    @Test
    public void proxyIgnoresRuntimeCacheFieldsWithoutPlatformAdapters() {
        Gson gson = new GsonBuilder().registerTypeAdapterFactory(new TypeAdapterFactory() {
            @Override
            public <T> TypeAdapter<T> create(Gson g, TypeToken<T> type) {
                String name = type.getRawType().getName();
                if (name.startsWith("java.net.") || name.startsWith("android.net.Uri")) {
                    throw new AssertionError("Should not inspect runtime cache field type " + name);
                }
                return null;
            }
        }).create();
        TypeToken<?> listType = TypeToken.getParameterized(List.class, Proxy.class);
        assertNotNull(gson.getAdapter(listType));

        String json = "{\"name\":\"safe\",\"hosts\":[\"media.invalid\"],\"urls\":[\"http://p.invalid:8080\"],"
                + "\"proxies\":{\"bad\":true},\"uris\":[{\"bad\":true}],\"wildcard\":true}";
        Proxy rule = gson.fromJson(json, Proxy.class);
        assertEquals(List.of("media.invalid"), rule.getHosts());
        assertTrue(rule.getProxies().isEmpty());
        assertEquals(Set.of("name", "hosts", "urls"), gson.toJsonTree(rule).getAsJsonObject().keySet());
        assertEquals(1, Proxy.arrayFrom(JsonParser.parseString("[" + json + "]")).size());
    }

    @Test
    public void cinemaNetworkTraceSkipsLoopbackShutdownProbeOnly() throws Exception {
        java.lang.reflect.Method skip = CinemaNetworkTrace.class.getDeclaredMethod("skip", Request.class, HttpUrl.class);
        skip.setAccessible(true);

        HttpUrl shutdownUrl = HttpUrl.get("http://127.0.0.1:9978/shutdown");
        Request shutdownReq = new Request.Builder().url(shutdownUrl).build();
        assertTrue((Boolean) skip.invoke(null, shutdownReq, shutdownUrl));

        HttpUrl mediaUrl = HttpUrl.get("http://127.0.0.1:9978/media?id=1");
        Request mediaReq = new Request.Builder().url(mediaUrl).build();
        assertFalse((Boolean) skip.invoke(null, mediaReq, mediaUrl));
    }

    @Test
    public void posterSourceResultsPrepareMatchesDirectAdd() {
        Vod matching = testVod("site-a", "1", "庆余年", "电视剧");
        Vod wrongKind = testVod("site-b", "2", "庆余年", "电影");
        Vod unrelated = testVod("site-c", "3", "完全无关", "电视剧");

        List<Vod> batch = List.of(matching, wrongKind, unrelated);
        SearchRelevance.Query query = new SearchRelevance.Query("庆余年", List.of(), "", null);

        PosterSourceResults direct = new PosterSourceResults(query, "site-a", List.of("site-a", "site-b", "site-c"), "tv", List.of());
        direct.add(batch);

        PosterSourceResults prepared = new PosterSourceResults(query, "site-a", List.of("site-a", "site-b", "site-c"), "tv", List.of());
        prepared.addPrepared(PosterSourceResults.prepare(batch, query, "tv"));

        assertEquals(direct.snapshot(true), prepared.snapshot(true));
        assertEquals(direct.hiddenCount(), prepared.hiddenCount());
        assertEquals(1, prepared.snapshot(true).size());
        assertEquals("site-a", prepared.snapshot(true).get(0).vod().getSiteKey());
    }

    private static Vod testVod(String site, String id, String name, String type) {
        Vod vod = new Vod() {
            @Override public boolean isFolder() { return false; }
            @Override public boolean isAction() { return false; }
        };
        vod.setSite(Site.get(site, site));
        vod.setId(id);
        vod.setName(name);
        vod.setTypeName(type);
        return vod;
    }
}
