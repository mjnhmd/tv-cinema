package com.fongmi.android.tv.bean;

import com.fongmi.android.tv.source.SourceAggregator;

import org.junit.Test;

import java.util.ArrayList;
import java.util.List;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotSame;
import static org.junit.Assert.assertTrue;

public class CinemaMobileFixesTest {

    @Test
    public void vodCopyIsolatesSourceCandidatesDuringAggregation() {
        Vod siteA = vod("庆余年2", "site-a", "101", "更新至10集");
        Vod siteB = vod("庆餘年 第二季", "site-b", "202", "HD");
        List<Vod> aggregated = new ArrayList<>();
        SourceAggregator aggregator = new SourceAggregator();

        aggregator.mergeInto(aggregated, List.of(siteA.copy()));
        aggregator.mergeInto(aggregated, List.of(siteB.copy()));

        assertEquals(1, aggregated.size());
        assertEquals(2, aggregated.get(0).getSourceCount());
        assertEquals(1, siteA.getSourceCount());
        assertEquals(1, siteB.getSourceCount());
        assertNotSame(siteA, aggregated.get(0));
    }

    @Test
    public void vodIsSameContentDetectsSourceCountChanges() {
        Vod first = vod("三体", "site-a", "1", "全30集");
        Vod second = vod("三体", "site-b", "2", "全30集");
        Vod snapshotOne = first.copy();

        List<Vod> aggregated = new ArrayList<>();
        SourceAggregator aggregator = new SourceAggregator();
        aggregator.mergeInto(aggregated, List.of(first.copy()));
        Vod beforeSecond = aggregated.get(0).copy();
        assertTrue(snapshotOne.isSameContent(beforeSecond));

        aggregator.mergeInto(aggregated, List.of(second.copy()));
        Vod afterSecond = aggregated.get(0).copy();

        assertEquals(1, beforeSecond.getSourceCount());
        assertEquals(2, afterSecond.getSourceCount());
        assertFalse(beforeSecond.isSameContent(afterSecond));
    }

    private static Vod vod(String name, String siteKey, String id, String remarks) {
        Vod vod = new Vod();
        vod.setId(id);
        vod.setName(name);
        vod.setPic("https://example.test/" + id + ".jpg");
        vod.setRemarks(remarks);
        vod.setSite(Site.get(siteKey, siteKey));
        return vod;
    }
}
