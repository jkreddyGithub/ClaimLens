package com.claimlens.core.engine;

import com.claimlens.core.domain.CoverageCode;
import com.claimlens.core.domain.Enrichment;
import com.claimlens.core.domain.FlagKind;
import com.claimlens.core.domain.FnolRecord;
import com.claimlens.core.domain.Policy;
import com.claimlens.core.domain.RuleFlag;

import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;

/**
 * C1–C5 deterministic coverage rule engine. Every threshold comes from the
 * versioned {@link RuleConfig}. The engine flags only; it never decides
 * wording and never executes actions. Disposition is a separate pure
 * function ({@link DispositionDecider}). Flags are returned strongest
 * first: C1 &gt; C3 &gt; C5 &gt; C2 &gt; C4.
 *
 * <p>Behavior mirrors the Python edition's engine flag for flag, including
 * detail strings, so the two editions can be compared number for number.
 */
public final class RuleEngine {

    private static final Map<CoverageCode, Integer> STRENGTH = Map.of(
            CoverageCode.C1, 0,
            CoverageCode.C3, 1,
            CoverageCode.C5, 2,
            CoverageCode.C2, 3,
            CoverageCode.C4, 4);

    private final RuleConfig config;

    public RuleEngine(RuleConfig config) {
        this.config = config;
    }

    public RuleConfig config() {
        return config;
    }

    public List<RuleFlag> evaluate(FnolRecord record, Enrichment enrichment) {
        RuleConfig cfg = config;
        List<RuleFlag> flags = new ArrayList<>();

        // C1 — data integrity (malformed values became data issues at parse)
        for (String issue : record.dataIssues()) {
            flags.add(new RuleFlag(CoverageCode.C1, FlagKind.DATA_INVALID, issue));
        }

        LocalDate incident = parseDate(record.incidentDate());
        LocalDate reported = parseDate(record.reportedDate());
        if (incident != null && reported != null && reported.isBefore(incident)) {
            flags.add(new RuleFlag(CoverageCode.C1, FlagKind.DATA_INVALID,
                    "reported_date " + record.reportedDate() + " is before incident_date "
                            + record.incidentDate()));
        }

        // C1 — coverage
        Policy policy = enrichment.policy();
        if (!enrichment.policyFound() || policy == null) {
            flags.add(new RuleFlag(CoverageCode.C1, FlagKind.POLICY_NOT_FOUND,
                    "policy " + record.policyNumber() + " not found in policy store"));
        } else if (!"active".equals(policy.status())) {
            flags.add(new RuleFlag(CoverageCode.C1, FlagKind.POLICY_INACTIVE,
                    "policy " + policy.policyNumber() + " status is '" + policy.status() + "'"));
        } else if (incident != null) {
            LocalDate start = parseDate(policy.periodStart());
            LocalDate end = parseDate(policy.periodEnd());
            if (start != null && end != null
                    && (incident.isBefore(start) || incident.isAfter(end))) {
                flags.add(new RuleFlag(CoverageCode.C1, FlagKind.OUTSIDE_PERIOD,
                        "incident " + record.incidentDate() + " outside policy period "
                                + policy.periodStart() + ".." + policy.periodEnd()));
            }
        }

        // C2 — timeliness
        if (incident != null && reported != null) {
            long days = ChronoUnit.DAYS.between(incident, reported);
            if (days > cfg.lateReportDays()) {
                flags.add(new RuleFlag(CoverageCode.C2, FlagKind.LATE_REPORT,
                        "reported " + days + " days after incident (limit "
                                + cfg.lateReportDays() + ")"));
            }
        }

        // C3 — injury always routes to a human specialist
        if (record.injuryReported()) {
            flags.add(new RuleFlag(CoverageCode.C3, FlagKind.INJURY,
                    "injury reported; injury claims are never auto-handled"));
        }

        // C4 — amount vs deductible / limit (needs a known policy)
        Double amount = record.estimatedAmount();
        if (policy != null && amount != null) {
            if (amount <= policy.deductible()) {
                flags.add(new RuleFlag(CoverageCode.C4, FlagKind.BELOW_DEDUCTIBLE,
                        String.format("estimate %.2f at or below deductible %.2f",
                                amount, policy.deductible())));
            } else if (amount > policy.limit()) {
                flags.add(new RuleFlag(CoverageCode.C4, FlagKind.EXCEEDS_LIMIT,
                        String.format("estimate %.2f exceeds policy limit %.2f",
                                amount, policy.limit())));
            }
        }

        // C5 — fraud indicators
        if (incident != null && enrichment.history().stream()
                .anyMatch(h -> h.incidentDate().equals(record.incidentDate()))) {
            flags.add(new RuleFlag(CoverageCode.C5, FlagKind.DUPLICATE_CLAIM,
                    "policy " + record.policyNumber()
                            + " already has a claim for incident date " + record.incidentDate()));
        }
        if (record.claimType() != null
                && record.claimType().strip().equalsIgnoreCase("theft")
                && (record.policeReportId() == null || record.policeReportId().isBlank())) {
            flags.add(new RuleFlag(CoverageCode.C5, FlagKind.THEFT_NO_POLICE_REPORT,
                    "theft claim with no police report on file"));
        }
        if (amount != null) {
            double bandLow = cfg.autoApprovalThreshold() * (1 - cfg.nearThresholdBandPct() / 100.0);
            if (bandLow <= amount && amount < cfg.autoApprovalThreshold()) {
                flags.add(new RuleFlag(CoverageCode.C5, FlagKind.NEAR_THRESHOLD,
                        String.format("estimate %.2f sits just below the auto-approval "
                                        + "threshold %.2f (possible splitting)",
                                amount, cfg.autoApprovalThreshold())));
            }
        }

        flags.sort(Comparator.comparingInt((RuleFlag f) -> STRENGTH.get(f.code()))
                .thenComparing(f -> f.kind().value()));
        return List.copyOf(flags);
    }

    private static LocalDate parseDate(String value) {
        if (value == null) {
            return null;
        }
        try {
            return LocalDate.parse(value);
        } catch (DateTimeParseException e) {
            return null;
        }
    }
}
