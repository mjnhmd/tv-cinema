package com.fongmi.android.tv.ui.home;

import com.fongmi.android.tv.bean.RexSection;

import org.junit.Test;

import java.util.List;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

public final class CinemaHomeFeedPlanTest {
    @Test public void defaultHomeRequestsOnlyVisibleShelvesWithHeroSourcesFirst() {
        List<String> keys = keys(PosterHomeCatalog.ALL);
        assertEquals(List.of("cn_movie", "cn_tv", "trending_day", "cn_series", "kr_series",
                "cn_variety", "anime_daily"), keys);
        assertEquals(keys.size(), keys.stream().distinct().count());
    }

    @Test public void eachCategoryKeepsItsSourcesWithoutLoadingUnrelatedCategories() {
        assertEquals(List.of("trending_day", "cn_movie", "douban_movie", "now_playing"), keys(PosterHomeCatalog.MOVIES));
        assertEquals(List.of("cn_top_movie", "cn_top_tv"), keys(PosterHomeCatalog.TOP));
        List<String> series = keys(PosterHomeCatalog.TV);
        assertEquals(List.of("trending_day", "cn_tv", "douban_tv", "popular_tv"), series.subList(0, 4));
        assertEquals(8, series.size());
        assertTrue(series.contains("anime_daily"));
    }

    private List<String> keys(int category) {
        return CinemaHomeFeedPlan.sections(category).stream().map(RexSection::getKey).toList();
    }
}
