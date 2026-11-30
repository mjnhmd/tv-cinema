package com.fongmi.android.tv.utils;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import java.io.IOException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import okhttp3.Call;
import okhttp3.Callback;
import okhttp3.HttpUrl;
import okhttp3.Request;
import okhttp3.Response;

/**
 * Shared in-memory cache and in-flight coalescer for TMDB search requests.
 *
 * <p>Both {@link TmdbLogoHelper} and {@link MediaRatingHelper} query the exact same TMDB
 * {@code search/tv} and {@code search/movie} endpoints when a detail page opens. Coalescing
 * concurrent lookups and caching responses (including empty results) removes duplicate calls.</p>
 */
public final class TmdbSearchCache {

    private static final long CACHE_TTL_MS = 30 * 60 * 1000L;
    private static final int MAX_ENTRIES = 128;

    private static final Object LOCK = new Object();
    private static final Map<String, CacheEntry> CACHE = new LinkedHashMap<>(64, 0.75f, true) {
        @Override
        protected boolean removeEldestEntry(Map.Entry<String, CacheEntry> eldest) {
            return size() > MAX_ENTRIES;
        }
    };
    private static final Map<String, InFlight> IN_FLIGHT = new HashMap<>();

    public interface Listener {

        void onBody(@NonNull String body);

        void onError(@NonNull Exception error);
    }

    private TmdbSearchCache() {
    }

    public static void fetch(@NonNull HttpUrl url, @Nullable Object tag, @NonNull Listener listener) {
        String key = url.toString();
        String cached = getCached(key, System.currentTimeMillis());
        if (cached != null) {
            listener.onBody(cached);
            return;
        }
        InFlight toStart = null;
        synchronized (LOCK) {
            cached = getCachedLocked(key, System.currentTimeMillis());
            if (cached != null) {
                listener.onBody(cached);
                return;
            }
            InFlight existing = IN_FLIGHT.get(key);
            if (existing != null) {
                existing.waiters.add(new Waiter(tag, listener));
                return;
            }
            InFlight created = new InFlight(key);
            created.waiters.add(new Waiter(tag, listener));
            created.call = TmdbNetwork.newCall(new Request.Builder().url(url).build());
            IN_FLIGHT.put(key, created);
            toStart = created;
        }
        final InFlight flight = toStart;
        flight.call.enqueue(new Callback() {
            @Override
            public void onFailure(@NonNull Call call, @NonNull IOException e) {
                List<Waiter> waiters = finish(flight, null);
                if (call.isCanceled()) return;
                for (Waiter waiter : waiters) {
                    if (!waiter.cancelled) waiter.listener.onError(e);
                }
            }

            @Override
            public void onResponse(@NonNull Call call, @NonNull Response response) {
                String body = null;
                Exception error = null;
                try (Response resp = response) {
                    if (!resp.isSuccessful() || resp.body() == null) {
                        throw new IOException("TMDB search failed: HTTP " + resp.code());
                    }
                    body = resp.body().string();
                } catch (Exception e) {
                    error = e;
                }
                List<Waiter> waiters = finish(flight, body);
                if (body != null) {
                    for (Waiter waiter : waiters) {
                        if (!waiter.cancelled) waiter.listener.onBody(body);
                    }
                } else if (!call.isCanceled()) {
                    Exception failure = error != null ? error : new IOException("TMDB search failed");
                    for (Waiter waiter : waiters) {
                        if (!waiter.cancelled) waiter.listener.onError(failure);
                    }
                }
            }
        });
    }

    public static void cancel(@Nullable Object tag) {
        if (tag == null) return;
        List<Call> toCancel = new ArrayList<>();
        synchronized (LOCK) {
            Iterator<Map.Entry<String, InFlight>> iterator = IN_FLIGHT.entrySet().iterator();
            while (iterator.hasNext()) {
                InFlight flight = iterator.next().getValue();
                boolean hasRemaining = false;
                for (Waiter waiter : flight.waiters) {
                    if (tag.equals(waiter.tag)) waiter.cancelled = true;
                    else if (!waiter.cancelled) hasRemaining = true;
                }
                if (!hasRemaining) {
                    iterator.remove();
                    if (flight.call != null) toCancel.add(flight.call);
                }
            }
        }
        for (Call call : toCancel) call.cancel();
    }

    public static void clear() {
        List<Call> toCancel = new ArrayList<>();
        synchronized (LOCK) {
            CACHE.clear();
            for (InFlight flight : IN_FLIGHT.values()) {
                for (Waiter waiter : flight.waiters) waiter.cancelled = true;
                if (flight.call != null) toCancel.add(flight.call);
            }
            IN_FLIGHT.clear();
        }
        for (Call call : toCancel) call.cancel();
    }

    @Nullable
    private static String getCached(String key, long now) {
        synchronized (LOCK) {
            return getCachedLocked(key, now);
        }
    }

    @Nullable
    private static String getCachedLocked(String key, long now) {
        CacheEntry entry = CACHE.get(key);
        if (entry == null) return null;
        if (now - entry.time >= CACHE_TTL_MS) {
            CACHE.remove(key);
            return null;
        }
        return entry.body;
    }

    private static List<Waiter> finish(InFlight flight, @Nullable String body) {
        synchronized (LOCK) {
            if (IN_FLIGHT.get(flight.key) == flight) IN_FLIGHT.remove(flight.key);
            if (body != null) CACHE.put(flight.key, new CacheEntry(body, System.currentTimeMillis()));
            return new ArrayList<>(flight.waiters);
        }
    }

    private static final class CacheEntry {
        private final String body;
        private final long time;

        private CacheEntry(String body, long time) {
            this.body = body;
            this.time = time;
        }
    }

    private static final class InFlight {
        private final String key;
        private final List<Waiter> waiters = new ArrayList<>();
        private Call call;

        private InFlight(String key) {
            this.key = key;
        }
    }

    private static final class Waiter {
        @Nullable private final Object tag;
        private final Listener listener;
        private volatile boolean cancelled;

        private Waiter(@Nullable Object tag, Listener listener) {
            this.tag = tag;
            this.listener = listener;
        }
    }
}
