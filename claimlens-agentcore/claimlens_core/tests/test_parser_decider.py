from claimlens_core import CoverageCode, Disposition, RuleFlag, decide, parse_batch
from claimlens_core.models import FlagKind


def flag(code):
    return RuleFlag(code=code, kind=FlagKind.INJURY, detail="x")


def test_decide_no_flags_fast_track():
    assert decide([]) == Disposition.FAST_TRACK


def test_decide_c2_c4_c5_adjuster_review():
    for code in (CoverageCode.C2, CoverageCode.C4, CoverageCode.C5):
        assert decide([flag(code)]) == Disposition.ADJUSTER_REVIEW


def test_decide_c1_or_c3_escalate():
    for code in (CoverageCode.C1, CoverageCode.C3):
        assert decide([flag(code)]) == Disposition.ESCALATE


def test_decide_c3_beats_c2():
    assert decide([flag(CoverageCode.C2), flag(CoverageCode.C3)]) == Disposition.ESCALATE


def test_parse_clean_batch():
    records = parse_batch(
        {
            "claims": [
                {
                    "claim_id": "A1",
                    "policy_number": "POL-1001",
                    "incident_date": "2026-10-02",
                    "reported_date": "2026-10-05",
                    "claim_type": "fire",
                    "description": "d",
                    "estimated_amount": 1200,
                    "injury_reported": False,
                    "third_party_involved": False,
                    "police_report_id": None,
                }
            ]
        }
    )
    assert len(records) == 1
    assert records[0].data_issues == ()
    assert records[0].estimated_amount == 1200.0


def test_parse_malformed_values_become_data_issues_not_crashes():
    records = parse_batch(
        {
            "claims": [
                {
                    "claim_id": "A2",
                    "policy_number": "POL-1001",
                    "incident_date": "10/02/2026",
                    "reported_date": "2026-10-05",
                    "claim_type": "fire",
                    "description": "d",
                    "estimated_amount": -50,
                    "injury_reported": False,
                }
            ]
        }
    )
    rec = records[0]
    assert rec.incident_date is None
    assert rec.estimated_amount is None
    assert len(rec.data_issues) == 2


def test_parse_duplicate_claim_id_flagged_not_merged():
    claim = {
        "claim_id": "DUP",
        "policy_number": "POL-1001",
        "incident_date": "2026-10-02",
        "reported_date": "2026-10-05",
        "claim_type": "fire",
        "description": "d",
        "estimated_amount": 1200,
    }
    records = parse_batch({"claims": [claim, dict(claim)]})
    assert len(records) == 2
    assert records[0].data_issues == ()
    assert any("duplicate claim_id" in i for i in records[1].data_issues)
