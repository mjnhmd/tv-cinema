package com.fongmi.android.tv.ui.activity;

import com.fongmi.android.tv.bean.DiscoverMediaKey;
import com.fongmi.android.tv.bean.Episode;
import com.fongmi.android.tv.bean.Flag;
import com.fongmi.android.tv.bean.History;
import com.fongmi.android.tv.bean.Site;
import com.fongmi.android.tv.bean.Vod;
import com.fongmi.android.tv.db.AppDatabase;
import com.fongmi.android.tv.source.EpisodeTarget;
import com.fongmi.android.tv.source.SmartSourceSelector;

import org.junit.Test;

import java.util.List;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;

public class LibraryResumeTest {

    @Test
    public void canResumeDirectlyRequiresValidSourceIdentityAndAvailableSite() {
        History valid = history("quark_site", "share123", "夸父原", "[726.60MB] 思想验证区域：TheCommunity.2024 E02.mp4", "quark://old-e02");
        assertTrue(LibraryNavigation.canResumeDirectly(valid, true));
        assertFalse(LibraryNavigation.canResumeDirectly(valid, false));
        assertFalse(LibraryNavigation.canResumeDirectly(null, true));

        History emptyVod = history("quark_site", "", "夸父原", "E02.mp4", "u");
        assertFalse(LibraryNavigation.canResumeDirectly(emptyVod, true));
    }

    @Test
    public void isMovieWorkRecognizesUnhydratedSeriesFromHistoryEvidence() {
        Vod stub = new Vod();
        stub.setId("share123");
        stub.setName("思想验证区域：The Community.2024");

        // Untyped summary without history remains film-default until detail arrives.
        assertTrue(LibraryDetailActivity.isMovieWork(null, stub, null));

        History withCoordinate = history("quark_site", "share123", "夸父原", "正片", "u");
        withCoordinate.setMediaSeason(1);
        withCoordinate.setMediaEpisode(2);
        assertFalse(LibraryDetailActivity.isMovieWork(null, stub, withCoordinate));

        History withEpisodeRemark = history("quark_site", "share123", "夸父原", "[726.60MB] 思想验证区域：TheCommunity.2024 E02.mp4", "u");
        assertFalse(LibraryDetailActivity.isMovieWork(null, stub, withEpisodeRemark));

        History generated = history("quark_site", "share123", "夸父原", "02", "u");
        generated.setEpisodeLabelGenerated(true);
        assertTrue(LibraryDetailActivity.isMovieWork(null, stub, generated));

        assertTrue(LibraryDetailActivity.isMovieWork(DiscoverMediaKey.parse("tmdb:movie:10"), stub, withCoordinate));
        assertFalse(LibraryDetailActivity.isMovieWork(DiscoverMediaKey.parse("tmdb:tv:10"), stub, null));
    }

    @Test
    public void findResumesRefreshedQuarkEpisodeBySavedFilename() {
        Episode e01 = Episode.create("[586.92MB] 思想验证区域：TheCommunity.2024 E01.mp4", "quark://new-stoken-e01");
        Episode e02 = Episode.create("[726.60MB] 思想验证区域：TheCommunity.2024 E02.mp4", "quark://new-stoken-e02");
        Episode e03 = Episode.create("[777.59MB] 思想验证区域：TheCommunity.2024 E03.mp4", "quark://new-stoken-e03");
        Flag flag = flag("夸父原", e01, e02, e03);
        Vod source = vod("quark_site", "share123", "思想验证区域：The Community.2024", flag);

        History saved = history("quark_site", "share123", "夸父原", "[726.60MB] 思想验证区域：TheCommunity.2024 E02.mp4", "quark://old-stoken-e02");
        saved.setMediaSeason(1);
        saved.setMediaEpisode(2);

        // Even under movie/null-target fallback, unique saved filename resumes E02 instead of failing.
        SmartSourceSelector.FlagSelection movieFallback = LibraryResourcesController.find(source, true, null, true, saved, null);
        assertNotNull(movieFallback);
        assertSame(e02, movieFallback.episode());

        // Series coordinate lookup with refreshed Quark URL resumes E02.
        SmartSourceSelector.FlagSelection seriesMatch = LibraryResourcesController.find(source, false, EpisodeTarget.coordinate(1, 2), true, saved, 1);
        assertNotNull(seriesMatch);
        assertSame(e02, seriesMatch.episode());

        // Without previous-history context, multi-episode share is still not auto-selected as a movie.
        assertNull(LibraryResourcesController.find(source, true, null, false, saved, null));
    }

    @Test
    public void findResumesAmbiguousPartFilenameWithRefreshedUrlOnSavedFlag() {
        Episode p1 = Episode.create("[17.87MB] E01 【P1】TC1(1).mp4", "quark://new-p1");
        Episode p2 = Episode.create("[17.01MB] E01 【P2】TC1(2).mp4", "quark://new-p2");
        Vod source = vod("quark_site", "share999", "思想验证区域", flag("夸父原", p1, p2));

        History saved = history("quark_site", "share999", "夸父原", "[17.01MB] E01 【P2】TC1(2).mp4", "quark://old-p2");
        EpisodeTarget target = EpisodeTarget.of(saved.getEpisode(), null);

        SmartSourceSelector.FlagSelection selection = LibraryResourcesController.find(source, false, target, true, saved, 1);
        assertNotNull(selection);
        assertSame(p2, selection.episode());
    }

    @Test
    public void selectMovieByNameDoesNotGuessDuplicateFilesWithDifferentUrls() {
        Episode dupA = Episode.create("导演剪辑版", "quark://url-a");
        Episode dupB = Episode.create("导演剪辑版", "quark://url-b");
        Vod source = vod("quark_site", "share1", "电影", flag("夸父原", dupA, dupB));

        assertNull(SmartSourceSelector.selectMovie(source, "quark://expired", "导演剪辑版", "夸父原"));
    }

    @Test
    public void matchesOriginalHistoryPreservesProgressAcrossRefreshedCloudUrl() {
        Episode e02 = Episode.create("[726.60MB] 思想验证区域：TheCommunity.2024 E02.mp4", "quark://new-stoken-e02");
        Episode e03 = Episode.create("[777.59MB] 思想验证区域：TheCommunity.2024 E03.mp4", "quark://new-stoken-e03");
        Flag flag = flag("夸父原", e02, e03);
        Vod source = vod("quark_site", "share123", "思想验证区域：The Community.2024", flag);

        History saved = history("quark_site", "share123", "夸父原", "[726.60MB] 思想验证区域：TheCommunity.2024 E02.mp4", "quark://old-stoken-e02");
        assertTrue(LibraryDetailActivity.matchesOriginalHistory(source, flag, e02, saved));
        assertFalse(LibraryDetailActivity.matchesOriginalHistory(source, flag, e03, saved));
        assertFalse(LibraryDetailActivity.matchesOriginalHistory(source, flag("其他线路", e02), e02, saved));

        saved.setEpisodeLabelGenerated(true);
        assertFalse(LibraryDetailActivity.matchesOriginalHistory(source, flag, e02, saved));
    }

    private static History history(String siteKey, String vodId, String flag, String remarks, String url) {
        History item = new History();
        item.setKey(siteKey + AppDatabase.SYMBOL + vodId + AppDatabase.SYMBOL + "1");
        item.setVodFlag(flag);
        item.setVodRemarks(remarks);
        item.setEpisodeUrl(url);
        return item;
    }

    private static Flag flag(String name, Episode... episodes) {
        Flag flag = new Flag(name);
        flag.getEpisodes().addAll(List.of(episodes));
        return flag;
    }

    private static Vod vod(String siteKey, String vodId, String name, Flag... flags) {
        Vod vod = new Vod();
        vod.setId(vodId);
        vod.setName(name);
        vod.setSite(Site.get(siteKey, siteKey));
        vod.setFlags(List.of(flags));
        return vod;
    }
}
