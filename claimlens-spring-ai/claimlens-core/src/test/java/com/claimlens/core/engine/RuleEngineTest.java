package com.claimlens.core.engine;

import com.claimlens.core.adapter.DataPack;
import com.claimlens.core.domain.CoverageCode;
import com.claimlens.core.domain.Enrichment;
import com.claimlens.core.domain.FlagKind;
import com.claimlens.core.domain.FnolRecord;
import com.claimlens.core.domain.RuleFlag;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class RuleEngineTest {

    private final RuleEngine engine = new RuleEngine(DataPack.ruleConfig());

    private static FnolRecord claim(String policy, String incident, String reported,
                                    double amount, boolean injury, String type, String police) {
        return new FnolRecord("CLM-T", policy, incident, reported, type, "test",
                amount, injury, false, police, List.of());
    }

    private Enrichment enrichmentFor(String policyNumber) {
        var policy = DataPack.policyStore().getPolicy(policyNumber);
        return new Enrichment(policy != null, policy,
                DataPack.claimHistory().historyFor(policyNumber),
                policy == null ? List.of("policy") : List.of());
    }

    private List<RuleFlag> flagsFor(FnolRecord record) {
        return engine.evaluate(record, enrichmentFor(record.policyNumber()));
    }

    @Test
    void ruleFileLoadsVersionAndThresholds() {
        RuleConfig cfg = DataPack.ruleConfig();
        assertEquals("2026.1", cfg.version());
        assertEquals(30, cfg.lateReportDays());
        assertEquals(1000.0, cfg.autoApprovalThreshold());
        assertEquals(10.0, cfg.nearThresholdBandPct());
    }

    @Test
    void cleanClaimHasNoFlags() {
        assertTrue(flagsFor(claim("POL-1001", "2026-09-10", "2026-09-12", 2500, false, "auto", null)).isEmpty());
    }

    @Test
    void inactivePolicyFlagsC1() {
        List<RuleFlag> flags = flagsFor(claim("POL-1003", "2026-09-10", "2026-09-12", 2000, false, "auto", null));
        assertEquals(1, flags.size());
        assertEquals(CoverageCode.C1, flags.get(0).code());
        assertEquals(FlagKind.POLICY_INACTIVE, flags.get(0).kind());
    }

    @Test
    void unknownPolicyFlagsC1NotFound() {
        List<RuleFlag> flags = flagsFor(claim("POL-9999", "2026-09-10", "2026-09-12", 2000, false, "auto", null));
        assertTrue(flags.stream().anyMatch(f -> f.kind() == FlagKind.POLICY_NOT_FOUND));
    }

    @Test
    void incidentOutsidePeriodFlagsC1() {
        List<RuleFlag> flags = flagsFor(claim("POL-1002", "2026-08-15", "2026-08-20", 1500, false, "auto", null));
        assertTrue(flags.stream().anyMatch(f -> f.kind() == FlagKind.OUTSIDE_PERIOD));
    }

    @Test
    void lateReportFlagsC2WithDayCount() {
        List<RuleFlag> flags = flagsFor(claim("POL-1001", "2026-08-01", "2026-09-15", 2000, false, "auto", null));
        assertEquals(1, flags.size());
        assertEquals(FlagKind.LATE_REPORT, flags.get(0).kind());
        assertTrue(flags.get(0).detail().contains("45 days"), flags.get(0).detail());
    }

    @Test
    void exactlyThirtyDaysIsNotLate() {
        assertTrue(flagsFor(claim("POL-1001", "2026-08-16", "2026-09-15", 2000, false, "auto", null)).isEmpty());
    }

    @Test
    void injuryFlagsC3() {
        List<RuleFlag> flags = flagsFor(claim("POL-1001", "2026-09-10", "2026-09-11", 4000, true, "auto", null));
        assertTrue(flags.stream().anyMatch(f -> f.code() == CoverageCode.C3));
    }

    @Test
    void belowDeductibleFlagsC4() {
        List<RuleFlag> flags = flagsFor(claim("POL-1001", "2026-09-10", "2026-09-12", 400, false, "auto", null));
        assertTrue(flags.stream().anyMatch(f -> f.kind() == FlagKind.BELOW_DEDUCTIBLE));
    }

    @Test
    void atDeductibleFlagsC4() {
        List<RuleFlag> flags = flagsFor(claim("POL-1001", "2026-09-10", "2026-09-12", 500, false, "auto", null));
        assertTrue(flags.stream().anyMatch(f -> f.kind() == FlagKind.BELOW_DEDUCTIBLE));
    }

    @Test
    void exceedsLimitFlagsC4() {
        List<RuleFlag> flags = flagsFor(claim("POL-1004", "2026-09-10", "2026-09-12", 15000, false, "property", null));
        assertTrue(flags.stream().anyMatch(f -> f.kind() == FlagKind.EXCEEDS_LIMIT));
    }

    @Test
    void duplicateHistoryFlagsC5() {
        List<RuleFlag> flags = flagsFor(claim("POL-1001", "2026-03-14", "2026-03-20", 2000, false, "auto", null));
        assertTrue(flags.stream().anyMatch(f -> f.kind() == FlagKind.DUPLICATE_CLAIM));
    }

    @Test
    void theftWithoutPoliceReportFlagsC5() {
        List<RuleFlag> flags = flagsFor(claim("POL-1001", "2026-09-05", "2026-09-06", 3000, false, "theft", null));
        assertTrue(flags.stream().anyMatch(f -> f.kind() == FlagKind.THEFT_NO_POLICE_REPORT));
    }

    @Test
    void theftWithPoliceReportIsClean() {
        assertTrue(flagsFor(claim("POL-1004", "2026-09-02", "2026-09-03", 2500, false, "theft", "PR-9")).isEmpty());
    }

    @Test
    void nearThresholdBandFlagsC5() {
        assertTrue(flagsFor(claim("POL-1001", "2026-09-08", "2026-09-09", 950, false, "auto", null))
                .stream().anyMatch(f -> f.kind() == FlagKind.NEAR_THRESHOLD));
        assertTrue(flagsFor(claim("POL-1001", "2026-09-08", "2026-09-09", 900, false, "auto", null))
                .stream().anyMatch(f -> f.kind() == FlagKind.NEAR_THRESHOLD));
    }

    @Test
    void outsideBandDoesNotFlagNearThreshold() {
        assertTrue(flagsFor(claim("POL-1001", "2026-09-08", "2026-09-09", 899.99, false, "auto", null))
                .stream().noneMatch(f -> f.kind() == FlagKind.NEAR_THRESHOLD));
        assertTrue(flagsFor(claim("POL-1001", "2026-09-08", "2026-09-09", 1000, false, "auto", null))
                .stream().noneMatch(f -> f.kind() == FlagKind.NEAR_THRESHOLD));
    }

    @Test
    void dataIssuesBecomeC1Flags() {
        FnolRecord bad = new FnolRecord("CLM-BAD", "POL-1001", null, "2026-09-10", "auto",
                "test", 2000.0, false, false, null, List.of("incident_date is malformed: 'not-a-date'"));
        List<RuleFlag> flags = flagsFor(bad);
        assertTrue(flags.stream().anyMatch(f -> f.code() == CoverageCode.C1
                && f.kind() == FlagKind.DATA_INVALID));
    }

    @Test
    void reportedBeforeIncidentFlagsC1() {
        List<RuleFlag> flags = flagsFor(claim("POL-1001", "2026-09-10", "2026-09-01", 2000, false, "auto", null));
        assertTrue(flags.stream().anyMatch(f -> f.kind() == FlagKind.DATA_INVALID
                && f.detail().contains("is before incident_date")));
    }

    @Test
    void flagsAreSortedStrongestFirst() {
        // G14 shape: late (C2) + injury (C3) -> C3 must sort before C2.
        List<RuleFlag> flags = flagsFor(claim("POL-1002", "2026-04-01", "2026-05-20", 5000, true, "auto", null));
        assertEquals(List.of(CoverageCode.C3, CoverageCode.C2),
                flags.stream().map(RuleFlag::code).toList());
    }
}
