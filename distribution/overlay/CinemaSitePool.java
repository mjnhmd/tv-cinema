package com.fongmi.android.tv.ui.custom;

import com.fongmi.android.tv.bean.Vod;
import com.fongmi.android.tv.source.MediaIdentity;
import com.fongmi.android.tv.source.MediaMatcher;

import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Independent manual site-switching pool for TV VideoActivity.
 * Keeps the currently playing source and expanded candidates across site switches
 * without mutating VodPlaybackState's automatic-fallback queue.
 */
public final class CinemaSitePool {

    private static final Pattern EPISODE_TAIL = Pattern.compile("\\s*第\\s*[0-9零〇一二两三四五六七八九十百千]+\\s*[期集话話].*$");
    private static final Pattern CJK_AMPERSAND = Pattern.compile("(?<=[\\u4e00-\\u9fff])&(?=[\\u4e00-\\u9fff])");
    private static final Pattern SUBTITLE_SPLIT = Pattern.compile("[：:｜|]");
    private final List<Vod> items = new ArrayList<>();

    public void clear() {
        items.clear();
    }

    public boolean isEmpty() {
        return items.isEmpty();
    }

    public int size() {
        return items.size();
    }

    public List<Vod> snapshot() {
        return new ArrayList<>(items);
    }

    /** Ensures the active playing source is present (inserted at index 0 if new, or refreshed in place). */
    public void ensureCurrent(Vod current) {
        if (!isValid(current)) return;
        int existing = indexOf(current.getSiteKey(), current.getId());
        if (existing >= 0) {
            mergeMetadata(items.get(existing), current);
        } else {
            items.add(0, copyShallow(current));
        }
    }

    /** Expands any aggregated source candidates and appends distinct (siteKey, id) entries. */
    public int addExpanded(List<Vod> raw) {
        if (raw == null || raw.isEmpty()) return 0;
        int added = 0;
        for (Vod entry : raw) {
            if (entry == null) continue;
            for (Vod option : entry.getSourceOptions()) {
                if (!isValid(option)) continue;
                int existing = indexOf(option.getSiteKey(), option.getId());
                if (existing >= 0) {
                    mergeMetadata(items.get(existing), option);
                } else {
                    items.add(copyShallow(option));
                    added++;
                }
            }
        }
        return added;
    }

    public int findIndex(String siteKey, String vodId) {
        if (siteKey == null || vodId == null || siteKey.isEmpty() || vodId.isEmpty()) return -1;
        return indexOf(siteKey, vodId);
    }

    public boolean hasOtherSite(String currentSiteKey, String currentVodId) {
        for (Vod item : items) {
            if (!sameSource(item, currentSiteKey, currentVodId)) return true;
        }
        return false;
    }

    /** Cleans descriptive episode/subtitle tails from a source title before querying other sites. */
    public static String searchKeyword(String rawTitle) {
        if (rawTitle == null) return "";
        String text = rawTitle.trim();
        if (text.isEmpty()) return "";
        Matcher episodeTail = EPISODE_TAIL.matcher(text);
        if (episodeTail.find() && episodeTail.start() >= 2) {
            text = text.substring(0, episodeTail.start()).trim();
        }
        if (text.length() > 16) {
            Matcher split = SUBTITLE_SPLIT.matcher(text);
            if (split.find() && split.start() >= 2) {
                text = text.substring(0, split.start()).trim();
            }
        }
        text = CJK_AMPERSAND.matcher(text).replaceAll("");
        return text.replaceAll("\\s+", " ").trim();
    }

    /** Matches cross-site picker candidates using normalized title + season/year compatibility. */
    public static boolean matchesSiteQuery(String query, Vod candidate) {
        if (query == null || candidate == null) return false;
        String q = query.trim();
        String name = candidate.getName() == null ? "" : candidate.getName().trim();
        if (q.isEmpty() || name.isEmpty()) return false;
        MediaIdentity expected = MediaMatcher.identity(q);
        MediaIdentity actual = MediaMatcher.identity(candidate);
        boolean yearOk = expected.getYear().isEmpty() || actual.getYear().isEmpty()
                || expected.getYear().equals(actual.getYear());
        boolean seasonOk = expected.getSeason() == null || actual.getSeason() == null
                || expected.getSeason().equals(actual.getSeason());
        boolean kindOk = expected.getKind() == MediaIdentity.Kind.UNKNOWN
                || actual.getKind() == MediaIdentity.Kind.UNKNOWN
                || expected.getKind() == actual.getKind();
        if (!yearOk || !seasonOk || !kindOk) return false;
        String expTitle = expected.getTitle();
        String actTitle = actual.getTitle();
        if (expTitle.isEmpty() || actTitle.isEmpty()) return name.contains(q);
        if (expTitle.equals(actTitle) || actTitle.contains(expTitle)) return true;
        return expTitle.contains(actTitle)
                && actTitle.length() >= 2
                && (actTitle.length() >= 4 || actTitle.length() * 2 >= expTitle.length());
    }

    private int indexOf(String siteKey, String vodId) {
        for (int i = 0; i < items.size(); i++) {
            if (sameSource(items.get(i), siteKey, vodId)) return i;
        }
        return -1;
    }

    private static boolean isValid(Vod item) {
        return item != null
                && item.getSiteKey() != null && !item.getSiteKey().isEmpty()
                && item.getId() != null && !item.getId().isEmpty();
    }

    private static boolean sameSource(Vod item, String siteKey, String vodId) {
        if (item == null || siteKey == null || vodId == null) return false;
        return siteKey.equals(item.getSiteKey()) && vodId.equals(item.getId());
    }

    private static Vod copyShallow(Vod source) {
        Vod copy = new Vod();
        copy.setSite(source.getSite());
        copy.setId(source.getId());
        copy.setName(source.getName());
        copy.setPic(source.getPic());
        copy.setRemarks(source.getRemarks());
        copy.setPlayId(source.getPlayId());
        return copy;
    }

    private static void mergeMetadata(Vod target, Vod incoming) {
        if (incoming.getSite() != null && (target.getSite() == null || target.getSiteName().isEmpty())) {
            target.setSite(incoming.getSite());
        }
        if (!incoming.getName().isEmpty() && target.getName().isEmpty()) target.setName(incoming.getName());
        if (!incoming.getPic().isEmpty() && target.getPic().isEmpty()) target.setPic(incoming.getPic());
        if (!incoming.getRemarks().isEmpty()) target.setRemarks(incoming.getRemarks());
    }
}
