"""One test per C1-C5 rule, plus ordering and the clean case."""

from claimlens_core import CoverageCode, FlagKind, Policy
from claimlens_core.models import HistoryEntry

from .conftest import POLICY, make_enrichment, make_record


def kinds(flags):
    return {(f.code, f.kind) for f in flags}


def test_clean_claim_has_no_flags(engine):
    assert engine.evaluate(make_record(), make_enrichment()) == []


def test_c1_policy_inactive(engine):
    inactive = POLICY.model_copy(update={"status": "inactive"})
    flags = engine.evaluate(make_record(), make_enrichment(policy=inactive))
    assert (CoverageCode.C1, FlagKind.POLICY_INACTIVE) in kinds(flags)


def test_c1_policy_not_found(engine):
    flags = engine.evaluate(make_record(), make_enrichment(policy=None))
    assert (CoverageCode.C1, FlagKind.POLICY_NOT_FOUND) in kinds(flags)


def test_c1_outside_period(engine):
    old = Policy(
        policy_number="POL-1002",
        status="active",
        period_start="2025-06-01",
        period_end="2026-05-31",
        deductible=250.0,
        limit=25000.0,
    )
    rec = make_record(policy_number="POL-1002", incident_date="2026-08-01", reported_date="2026-08-03")
    flags = engine.evaluate(rec, make_enrichment(policy=old))
    assert (CoverageCode.C1, FlagKind.OUTSIDE_PERIOD) in kinds(flags)


def test_c1_data_issue_from_parser(engine):
    rec = make_record(data_issues=("incident_date is malformed: '10/02/2026'",), incident_date=None)
    flags = engine.evaluate(rec, make_enrichment())
    assert (CoverageCode.C1, FlagKind.DATA_INVALID) in kinds(flags)


def test_c2_late_report(engine):
    rec = make_record(incident_date="2026-08-01", reported_date="2026-09-15")
    flags = engine.evaluate(rec, make_enrichment())
    assert (CoverageCode.C2, FlagKind.LATE_REPORT) in kinds(flags)


def test_c2_exactly_30_days_is_not_late(engine):
    rec = make_record(incident_date="2026-09-01", reported_date="2026-10-01")
    flags = engine.evaluate(rec, make_enrichment())
    assert (CoverageCode.C2, FlagKind.LATE_REPORT) not in kinds(flags)


def test_c3_injury(engine):
    flags = engine.evaluate(make_record(injury_reported=True), make_enrichment())
    assert (CoverageCode.C3, FlagKind.INJURY) in kinds(flags)


def test_c4_below_deductible(engine):
    flags = engine.evaluate(make_record(estimated_amount=300.0), make_enrichment())
    assert (CoverageCode.C4, FlagKind.BELOW_DEDUCTIBLE) in kinds(flags)


def test_c4_exceeds_limit(engine):
    flags = engine.evaluate(make_record(estimated_amount=60000.0), make_enrichment())
    assert (CoverageCode.C4, FlagKind.EXCEEDS_LIMIT) in kinds(flags)


def test_c5_duplicate_claim(engine):
    hist = [
        HistoryEntry(
            claim_id="CLM-OLD",
            policy_number="POL-1001",
            incident_date="2026-10-02",
            claim_type="water_damage",
            status="closed",
        )
    ]
    flags = engine.evaluate(make_record(), make_enrichment(history=hist))
    assert (CoverageCode.C5, FlagKind.DUPLICATE_CLAIM) in kinds(flags)


def test_c5_theft_without_police_report(engine):
    rec = make_record(claim_type="theft", police_report_id=None)
    flags = engine.evaluate(rec, make_enrichment())
    assert (CoverageCode.C5, FlagKind.THEFT_NO_POLICE_REPORT) in kinds(flags)


def test_c5_theft_with_police_report_is_clean(engine):
    rec = make_record(claim_type="theft", police_report_id="PR-1", estimated_amount=2000.0)
    flags = engine.evaluate(rec, make_enrichment())
    assert (CoverageCode.C5, FlagKind.THEFT_NO_POLICE_REPORT) not in kinds(flags)


def test_c5_near_threshold(engine):
    # band: 900 <= amount < 1000 (threshold 1000, band 10%)
    flags = engine.evaluate(make_record(estimated_amount=950.0), make_enrichment())
    assert (CoverageCode.C5, FlagKind.NEAR_THRESHOLD) in kinds(flags)


def test_c5_at_threshold_is_not_near(engine):
    flags = engine.evaluate(make_record(estimated_amount=1000.0), make_enrichment())
    assert (CoverageCode.C5, FlagKind.NEAR_THRESHOLD) not in kinds(flags)


def test_flags_sorted_strongest_first(engine):
    rec = make_record(injury_reported=True, incident_date="2026-08-01", reported_date="2026-09-15")
    flags = engine.evaluate(rec, make_enrichment(policy=None))
    codes = [f.code for f in flags]
    assert codes == sorted(codes, key=lambda c: {"C1": 0, "C3": 1, "C5": 2, "C2": 3, "C4": 4}[c.value])
    assert codes[0] == CoverageCode.C1
