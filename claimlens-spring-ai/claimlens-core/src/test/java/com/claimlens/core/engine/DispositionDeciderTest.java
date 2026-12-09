package com.claimlens.core.engine;

import com.claimlens.core.domain.CoverageCode;
import com.claimlens.core.domain.Disposition;
import com.claimlens.core.domain.FlagKind;
import com.claimlens.core.domain.RuleFlag;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;

class DispositionDeciderTest {

    private static RuleFlag flag(CoverageCode code) {
        return new RuleFlag(code, FlagKind.DATA_INVALID, "x");
    }

    @Test
    void noFlagsFastTrack() {
        assertEquals(Disposition.FAST_TRACK, DispositionDecider.decide(List.of()));
    }

    @Test
    void c2AloneIsAdjusterReview() {
        assertEquals(Disposition.ADJUSTER_REVIEW, DispositionDecider.decide(List.of(flag(CoverageCode.C2))));
    }

    @Test
    void c4AndC5AreAdjusterReview() {
        assertEquals(Disposition.ADJUSTER_REVIEW,
                DispositionDecider.decide(List.of(flag(CoverageCode.C4), flag(CoverageCode.C5))));
    }

    @Test
    void c1Escalates() {
        assertEquals(Disposition.ESCALATE,
                DispositionDecider.decide(List.of(flag(CoverageCode.C2), flag(CoverageCode.C1))));
    }

    @Test
    void c3Escalates() {
        assertEquals(Disposition.ESCALATE,
                DispositionDecider.decide(List.of(flag(CoverageCode.C5), flag(CoverageCode.C3))));
    }
}
