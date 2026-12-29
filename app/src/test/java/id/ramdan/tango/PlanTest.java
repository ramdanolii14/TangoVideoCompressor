package id.ramdan.tango;

import org.junit.Test;
import static org.junit.Assert.*;

public class PlanTest {
    @Test public void presetsFitIncludingLargeTargets() {
        for (Plan.Preset p : Plan.PRESETS) {
            long limit = p.mb() * 1000000L;
            Plan x = Plan.calculate(8000000000L, 180000, 3840, 2160, true, limit, 50, 0, 0, 0);
            assertEquals(limit, x.ceiling());
            assertTrue(x.estimate() <= limit);
            assertTrue(x.width() <= 3840 && x.height() <= 2160);
            assertTrue(x.retry(limit + 2000000, 180000, -1).videoRate() < x.videoRate());
            assertNull(x.retry(limit, 180000, -1));
        }
    }

    @Test public void discordSixMinuteClipAdaptsToOvershoot() {
        long ms = 364344;
        long limit = Plan.PRESETS[0].mb() * 1000000L;
        Plan first = Plan.calculate(28000000, ms, 1920, 1080, true, limit, 45, 0, 0, 0);
        assertEquals(20000000, first.ceiling());
        assertEquals(64000, first.audioRate());
        assertEquals(360, first.height());
        assertTrue(first.estimate() <= 19100000);
        Plan next = first.retry(32527825, ms, 64000);
        assertEquals(first.ceiling(), next.ceiling());
        assertEquals(48000, next.audioRate());
        assertEquals(512, next.width());
        assertEquals(288, next.height());
        assertTrue(next.videoRate() < 210000);
        assertTrue(next.estimate() < first.estimate());
        assertNull(next.retry(19999999, ms, 48000));
        Plan highAudio = first.retry(32527825, ms, 192000);
        assertTrue(highAudio.videoRate() > next.videoRate());
        assertTrue(highAudio.videoRate() < first.videoRate());
        assertEquals(next, first.retry(32527825, ms, -1));
    }

    @Test public void oversizedRetryPreservesCustomResolutionAndMute() {
        Plan plan = Plan.calculate(28000000, 364344, 1080, 1920, false, 20000000, 45, -1, 540, 960);
        Plan next = plan.retry(32527825, 364344, -1);
        assertEquals(540, next.width());
        assertEquals(960, next.height());
        assertEquals(0, next.audioRate());
        assertTrue(next.videoRate() < plan.videoRate());
        assertEquals(20000000, next.ceiling());
    }

    @Test public void lowBitrateCanStillRecoverWithoutRemovingAudio() {
        Plan plan = Plan.calculate(28000000, 364344, 640, 360, true, 7800000, 45, 360, 0, 0);
        Plan next = plan.retry(32527825, 364344, 48000);
        assertEquals(64000, next.videoRate());
        assertEquals(48000, next.audioRate());
        assertEquals(360, next.height());
        assertNull(next.retry(32527825, 364344, 48000));
    }

    @Test public void shortClipsAvoidFixedMp4Reservation() {
        Plan small = Plan.calculate(322000,2500,320,240,true,0,45,0,0,0);
        assertFalse(small.fitsStreamableHeader());
        assertTrue(small.estimate() < 177100);
        Plan large = Plan.calculate(80000000,60000,1920,1080,true,20000000,50,0,0,0);
        assertTrue(large.fitsStreamableHeader());
    }

    @Test public void rotationAndMute() {
        Plan x = Plan.calculate(80000000, 80000, 1080, 1920, false, 0, 50, 720, 0, 0);
        assertEquals(720, x.width());
        assertEquals(1280, x.height());
        assertEquals(0, x.audioRate());
        assertEquals(40000000, x.ceiling());
        assertEquals(40000000, x.estimate(), 900000);
    }

    @Test public void reductionShrinksEstimate() {
        long last = Long.MAX_VALUE;
        for (int i = 1; i <= 95; i++) {
            Plan x = Plan.calculate(100000000,60000,1920,1080,true,0,i,1080,0,0);
            assertTrue(x.estimate() < last);
            last = x.estimate();
        }
    }

    @Test public void customSizePreservesCanvas() {
        Plan x = Plan.calculate(30000000,50000,1920,1080,true,0,42,-1,1000,1000);
        assertEquals(1000, x.width());
        assertEquals(1000, x.height());
        assertTrue(x.audioRate() > 0);
        assertThrows(IllegalArgumentException.class, () ->
                Plan.calculate(30000000,50000,1920,1080,true,0,42,-1,721,1000));
    }

    @Test public void smallSourceIsNeverEnlarged() {
        Plan x = Plan.calculate(3000000,10000,640,360,false,20000000,50,1080,0,0);
        assertTrue(x.ceiling() < 3000000);
        assertEquals(360,x.height());
    }

    @Test public void tinyBudgetFailsBeforeEncoding() {
        assertThrows(IllegalArgumentException.class, () ->
                Plan.calculate(5000000000L,3600000,1920,1080,true,20000000,50,0,0,0));
    }

    @Test public void releaseTagsCompareNumerically() {
        assertTrue(Plan.newer("v1.10.0", "1.9.4"));
        assertTrue(Plan.newer("2.0", "1.9.4"));
        assertFalse(Plan.newer("v1.0.0", "1.0.0"));
        assertFalse(Plan.newer("v1.0.0-rc1", "0.9.0"));
        assertFalse(Plan.newer("v1.0.1", "1.1.0"));
        assertFalse(Plan.newer("nightly", "1.1.0"));
    }
}
