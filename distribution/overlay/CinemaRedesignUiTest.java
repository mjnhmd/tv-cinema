package com.fongmi.android.tv.ui;

import android.view.KeyEvent;

import com.fongmi.android.tv.bean.Site;
import com.fongmi.android.tv.bean.Vod;
import com.fongmi.android.tv.playback.vod.VodPlaybackState;
import com.fongmi.android.tv.ui.activity.VideoActivity;
import com.fongmi.android.tv.ui.adapter.CollectAdapter;
import com.fongmi.android.tv.ui.custom.CinemaSitePool;
import com.fongmi.android.tv.ui.custom.CinemaSkipShortcut;
import com.fongmi.android.tv.ui.custom.CustomKeyDownVod;
import com.fongmi.android.tv.ui.holder.CinemaSearchCardHolder;
import com.fongmi.android.tv.ui.presenter.DiscoverHeroPresenter;

import org.junit.Test;

import java.util.List;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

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

    @Test
    public void skipShortcutDecidesIntroOutroAndMiddleWindowsSafely() {
        long episode45m = 45 * 60_000L;

        // Intro with saved opening -> skip to opening
        CinemaSkipShortcut.Decision skipIntro = CinemaSkipShortcut.decide(20_000L, episode45m, 105_000L, 0L);
        assertEquals(CinemaSkipShortcut.Action.SKIP_INTRO, skipIntro.action);
        assertEquals(105_000L, skipIntro.targetMs);

        // Intro without saved opening -> mark current position
        CinemaSkipShortcut.Decision markIntro = CinemaSkipShortcut.decide(95_000L, episode45m, 0L, 0L);
        assertEquals(CinemaSkipShortcut.Action.MARK_INTRO, markIntro.action);
        assertEquals(95_000L, markIntro.targetMs);

        // First 2 seconds without saved opening -> open settings rather than saving 0s
        CinemaSkipShortcut.Decision earlyFallback = CinemaSkipShortcut.decide(1_500L, episode45m, 0L, 0L);
        assertEquals(CinemaSkipShortcut.Action.OPEN_SKIP_SETTINGS, earlyFallback.action);

        // Middle of episode -> open skip settings, never guess seek
        CinemaSkipShortcut.Decision middle = CinemaSkipShortcut.decide(20 * 60_000L, episode45m, 105_000L, 120_000L);
        assertEquals(CinemaSkipShortcut.Action.OPEN_SKIP_SETTINGS, middle.action);

        // Outro with saved ending -> jump to next episode
        CinemaSkipShortcut.Decision skipOutro = CinemaSkipShortcut.decide(43 * 60_000L, episode45m, 105_000L, 120_000L);
        assertEquals(CinemaSkipShortcut.Action.SKIP_OUTRO_NEXT, skipOutro.action);

        // Outro without saved ending -> mark remaining duration
        CinemaSkipShortcut.Decision markOutro = CinemaSkipShortcut.decide(43 * 60_000L, episode45m, 105_000L, 0L);
        assertEquals(CinemaSkipShortcut.Action.MARK_OUTRO, markOutro.action);
        assertEquals(2 * 60_000L, markOutro.targetMs);

        // Unknown duration -> safe fallback
        CinemaSkipShortcut.Decision unknown = CinemaSkipShortcut.decide(10_000L, 0L, 0L, 0L);
        assertEquals(CinemaSkipShortcut.Action.OPEN_SKIP_SETTINGS, unknown.action);
    }

    @Test
    public void skipShortcutRespectsOpEdLimitForShortEpisodes() {
        long short12m = 12 * 60_000L; // Constant.getOpEdLimit -> 3 minutes

        // At 8:00 (4 minutes remaining > 3m op/ed limit) -> must NOT save unenforceable 4m outro!
        CinemaSkipShortcut.Decision outsideLimit = CinemaSkipShortcut.decide(8 * 60_000L, short12m, 0L, 0L);
        assertEquals(CinemaSkipShortcut.Action.OPEN_SKIP_SETTINGS, outsideLimit.action);

        // At 10:00 (2 minutes remaining <= 3m limit) -> mark outro cleanly.
        CinemaSkipShortcut.Decision insideLimit = CinemaSkipShortcut.decide(10 * 60_000L, short12m, 0L, 0L);
        assertEquals(CinemaSkipShortcut.Action.MARK_OUTRO, insideLimit.action);
        assertEquals(2 * 60_000L, insideLimit.targetMs);

        // At 3:30 (> 3m intro limit on 12m video) -> open settings instead of saving invalid intro.
        CinemaSkipShortcut.Decision introOutsideLimit = CinemaSkipShortcut.decide(210_000L, short12m, 0L, 0L);
        assertEquals(CinemaSkipShortcut.Action.OPEN_SKIP_SETTINGS, introOutsideLimit.action);
    }

    @Test
    public void sitePoolKeepsCurrentExpandsCandidatesAndPreservesPreviousSiteAfterSwitch() {
        CinemaSitePool pool = new CinemaSitePool();
        Vod siteA = vod("site_a", "极速站", "100", "庆余年", "4K");
        Vod siteB = vod("site_b", "备用站", "100", "庆余年", "1080P");
        Vod siteC = vod("site_c", "蓝光站", "200", "庆余年", "全36集");
        siteB.setSourceCandidates(List.of(siteC));

        pool.ensureCurrent(siteA);
        assertFalse(pool.hasOtherSite("site_a", "100"));

        int added = pool.addExpanded(List.of(siteB));
        assertEquals("Aggregated siteB + nested siteC must both be expanded", 2, added);
        assertEquals(3, pool.size());
        assertTrue(pool.hasOtherSite("site_a", "100"));
        assertEquals(0, pool.findIndex("site_a", "100"));
        assertEquals(1, pool.findIndex("site_b", "100"));
        assertEquals(2, pool.findIndex("site_c", "200"));

        // After switching from site_a -> site_b, site_a remains selectable and site_b becomes index 1.
        pool.ensureCurrent(vod("site_b", "备用站", "100", "庆余年", "1080P HDR"));
        assertEquals(3, pool.size());
        assertEquals(0, pool.findIndex("site_a", "100"));
        assertEquals(1, pool.findIndex("site_b", "100"));
        assertEquals("1080P HDR", pool.snapshot().get(1).getRemarks());
        assertEquals(-1, pool.findIndex("missing_site", "999"));
    }

    @Test
    public void sitePoolSearchKeywordAndMatcherHandleLongDescriptiveTitles() {
        String cleaned = CinemaSitePool.searchKeyword("喜人&奇妙夜3 第3季 第2期：初舞台排位战！快乐回归燃炸全场～");
        assertEquals("喜人奇妙夜3 第3季", cleaned);
        assertEquals("复仇者联盟：终局之战", CinemaSitePool.searchKeyword("复仇者联盟：终局之战"));
        assertEquals("Fast & Furious", CinemaSitePool.searchKeyword("Fast & Furious"));

        assertTrue(CinemaSitePool.matchesSiteQuery(cleaned, vod("s1", "优汐", "1", "喜人奇妙夜3", "")));
        assertTrue(CinemaSitePool.matchesSiteQuery(cleaned, vod("s2", "荐片", "2", "喜人奇妙夜", "")));
        assertFalse("Must reject different season",
                CinemaSitePool.matchesSiteQuery(cleaned, vod("s3", "优汐", "3", "喜人奇妙夜2", "")));
        assertFalse("Must reject single-char noise title",
                CinemaSitePool.matchesSiteQuery(cleaned, vod("s4", "噪站", "4", "夜", "")));
        assertFalse("Must reject empty normalized title",
                CinemaSitePool.matchesSiteQuery(cleaned, vod("s5", "噪站", "5", "4K 2026", "")));
    }

    @Test
    public void longDownContinuationConsumesSameGestureRepeatsAndReleasesOnNewPress() {
        // Remaining ACTION_DOWN repeats of the long-press gesture must be consumed.
        assertEquals(CustomKeyDownVod.LONG_DOWN_CONSUME_CONTINUE,
                CustomKeyDownVod.classifyLongDownContinuation(1000L, KeyEvent.ACTION_DOWN, 3, 1000L));
        // Final ACTION_UP of the long-press gesture must be consumed and end suppression.
        assertEquals(CustomKeyDownVod.LONG_DOWN_CONSUME_END,
                CustomKeyDownVod.classifyLongDownContinuation(1000L, KeyEvent.ACTION_UP, 0, 1000L));
        // A brand-new independent press (repeat 0, different downTime) releases suppression.
        assertEquals(CustomKeyDownVod.LONG_DOWN_RELEASE,
                CustomKeyDownVod.classifyLongDownContinuation(1000L, KeyEvent.ACTION_DOWN, 0, 2500L));
    }

    @Test
    public void heroNextAdvanceIndexSkipsFailedCandidatesWithoutStalling() {
        assertEquals(1, DiscoverHeroPresenter.nextAdvanceIndex(0, 5, 0));
        assertEquals(2, DiscoverHeroPresenter.nextAdvanceIndex(0, 5, 1));
        assertEquals(3, DiscoverHeroPresenter.nextAdvanceIndex(0, 5, 2));
        assertEquals(4, DiscoverHeroPresenter.nextAdvanceIndex(0, 5, 3));
        assertEquals(1, DiscoverHeroPresenter.nextAdvanceIndex(0, 5, 4));
        assertEquals(0, DiscoverHeroPresenter.nextAdvanceIndex(4, 5, 0));
        assertEquals(1, DiscoverHeroPresenter.nextAdvanceIndex(4, 5, 1));
        assertEquals(1, DiscoverHeroPresenter.nextAdvanceIndex(0, 2, 0));
        assertEquals(1, DiscoverHeroPresenter.nextAdvanceIndex(0, 2, 3));
        assertEquals(0, DiscoverHeroPresenter.nextAdvanceIndex(0, 1, 0));
    }

    private static Vod vod(String siteKey, String siteName, String id, String name, String remarks) {
        Vod item = new Vod();
        item.setSite(Site.get(siteKey, siteName));
        item.setId(id);
        item.setName(name);
        item.setRemarks(remarks);
        return item;
    }
}
