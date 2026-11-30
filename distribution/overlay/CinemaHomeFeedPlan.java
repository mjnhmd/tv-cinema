package com.fongmi.android.tv.ui.home;

import com.fongmi.android.tv.bean.RexSection;
import com.fongmi.android.tv.ui.rex.RexSections;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

public final class CinemaHomeFeedPlan {
    private CinemaHomeFeedPlan() {}

    public static List<RexSection> sections(int category) {
        List<RexSection> available = RexSections.home();
        Map<String, RexSection> result = new LinkedHashMap<>();
        if (category == PosterHomeCatalog.MOVIES || category == PosterHomeCatalog.TV) {
            RexSection trending = RexSections.byKey("trending_day");
            if (trending != null) result.put(trending.getKey(), trending);
        }
        for (String key : PosterHomeCatalog.compactKeys(category)) {
            RexSection section = RexSections.byKey(key);
            if (section != null) result.putIfAbsent(section.getKey(), section);
        }
        if (category == PosterHomeCatalog.ALL || category == PosterHomeCatalog.TV) {
            for (RexSection section : available) {
                if (section.isShelf()) result.putIfAbsent(section.getKey(), section);
            }
        }
        return new ArrayList<>(result.values());
    }
}
