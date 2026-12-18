package com.fongmi.android.tv.ui;

import com.fongmi.android.tv.bean.Site;
import com.fongmi.android.tv.bean.Vod;
import com.fongmi.android.tv.playback.vod.VodPlaybackState;
import com.fongmi.android.tv.ui.activity.VideoActivity;
import com.fongmi.android.tv.ui.adapter.CollectAdapter;
import com.fongmi.android.tv.ui.holder.CinemaSearchCardHolder;

import org.junit.Test;

import java.util.List;

import static org.junit.Assert.assertEquals;

public class CinemaRedesignUiTest {

    @Test
    public void searchCardFormatsMetaInfoSeparatelyFromSite() {
        assertEquals("· 2024 · ★ 8.6", CinemaSearchCardHolder.formatMetaInfo("2024", "8.6", true));
        assertEquals("· 2024", CinemaSearchCardHolder.formatMetaInfo("2024", "", true));
        assertEquals("· ★ 9.1", CinemaSearchCardHolder.formatMetaInfo("", "9.1", true));
        assertEquals("2024 · ★ 8.6", CinemaSearchCardHolder.formatMetaInfo("2024", "8.6", false));
        assertEquals("", CinemaSearchCardHolder.formatMetaInfo("", "", true));
        assertEquals("", CinemaSearchCardHolder.formatMetaInfo(null, null, false));
    }

    @Test
    public void searchCardKeepsRawRemarkWhenGroupedWithMultipleSources() {
        assertEquals("4K · 全36集", CinemaSearchCardHolder.formatRemark("4K · 全36集", 1, "4K · 全36集"));
        assertEquals("4K · 全36集 · 3 个来源", CinemaSearchCardHolder.formatRemark("4K · 全36集", 3, "3 个来源"));
        assertEquals("3 个来源", CinemaSearchCardHolder.formatRemark("", 3, "3 个来源"));
        assertEquals("", CinemaSearchCardHolder.formatRemark("", 1, ""));
    }

    @Test
    public void collectAdapterFormatsSiteTabWithCounts() {
        assertEquals("全部 23", CollectAdapter.formatTabLabel("全部", 0, 0, 23));
        assertEquals("全部", CollectAdapter.formatTabLabel("全部", 0, 0, 0));
        assertEquals("极速影视 4", CollectAdapter.formatTabLabel("极速影视", 1, 4, 23));
        assertEquals("极速影视", CollectAdapter.formatTabLabel("极速影视", 1, 0, 23));
        assertEquals("", CollectAdapter.formatTabLabel("", 1, 0, 0));
    }

    @Test
    public void detailFormatsPlaybackStatusAndSitePickerLabels() {
        assertEquals("极速影视 · 线路1 · 第12集", VideoActivity.formatPlaybackStatus("极速影视", "线路1", "第12集"));
        assertEquals("极速影视 · 第12集", VideoActivity.formatPlaybackStatus("极速影视", "", "第12集"));
        assertEquals("✓ 极速影视 · 庆余年 第二季 · 4K (当前)",
                VideoActivity.formatSiteOption("极速影视", "庆余年 第二季", "4K", true, "当前"));
        assertEquals("备用站 · 庆余年 第二季 · 全36集",
                VideoActivity.formatSiteOption("备用站", "庆余年 第二季", "全36集", false, "当前"));
    }

    @Test
    public void vodPlaybackStateAccumulatesDistinctCandidateSites() {
        VodPlaybackState state = new VodPlaybackState();
        Vod a1 = new Vod();
        a1.setSite(Site.get("site_a", "站点A"));
        a1.setId("100");
        Vod a1Dup = new Vod();
        a1Dup.setSite(Site.get("site_a", "站点A"));
        a1Dup.setId("100");
        Vod b1 = new Vod();
        b1.setSite(Site.get("site_b", "站点B"));
        b1.setId("100");

        state.addSources(List.of(a1));
        state.addSources(List.of(a1Dup, b1));
        assertEquals(2, state.getSources().size());
        assertEquals("site_a", state.getSources().get(0).getSiteKey());
        assertEquals("site_b", state.getSources().get(1).getSiteKey());
    }
}
