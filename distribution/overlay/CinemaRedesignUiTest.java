package com.fongmi.android.tv.ui;

import com.fongmi.android.tv.ui.adapter.CollectAdapter;
import com.fongmi.android.tv.ui.holder.CinemaSearchCardHolder;

import org.junit.Test;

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
}
