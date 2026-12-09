"""Golden dataset: 15 synthetic claims with known dispositions (T022).

Expected tallies: FAST_TRACK 3, ADJUSTER_REVIEW 6, ESCALATE 6.
Policies: POL-1001 active 2026 (ded 500, limit 50000);
POL-1002 active 2025-06-01..2026-05-31 (ded 250, limit 25000);
POL-1003 inactive (ded 1000, limit 100000);
POL-1004 active 2026 (ded 500, limit 10000).
History: POL-1001 incident 2026-03-14; POL-1004 incident 2026-05-20.
Rules v2026.1: late > 30 days; auto-approval threshold 1000, band 10%.
"""

from __future__ import annotations


def _claim(**kw: object) -> dict:
    base = {
        "claim_type": "auto",
        "description": "golden case",
        "injury_reported": False,
        "third_party_involved": False,
        "police_report_id": None,
    }
    base.update(kw)
    return base


# (claim, expected_disposition)
GOLDEN: list[tuple[dict, str]] = [
    # G01 clean -> FAST_TRACK
    (_claim(claim_id="CLM-G01", policy_number="POL-1001",
            incident_date="2026-09-10", reported_date="2026-09-12",
            estimated_amount=2500), "FAST_TRACK"),
    # G02 clean, second policy -> FAST_TRACK
    (_claim(claim_id="CLM-G02", policy_number="POL-1004", claim_type="property",
            incident_date="2026-09-01", reported_date="2026-09-05",
            estimated_amount=3000), "FAST_TRACK"),
    # G03 late report (45 days) -> C2 -> ADJUSTER_REVIEW
    (_claim(claim_id="CLM-G03", policy_number="POL-1001",
            incident_date="2026-08-01", reported_date="2026-09-15",
            estimated_amount=2000), "ADJUSTER_REVIEW"),
    # G04 injury -> C3 -> ESCALATE
    (_claim(claim_id="CLM-G04", policy_number="POL-1001",
            incident_date="2026-09-10", reported_date="2026-09-11",
            estimated_amount=4000, injury_reported=True), "ESCALATE"),
    # G05 inactive policy -> C1 -> ESCALATE
    (_claim(claim_id="CLM-G05", policy_number="POL-1003",
            incident_date="2026-09-10", reported_date="2026-09-12",
            estimated_amount=2000), "ESCALATE"),
    # G06 unknown policy -> C1 + partial -> ESCALATE
    (_claim(claim_id="CLM-G06", policy_number="POL-9999",
            incident_date="2026-09-10", reported_date="2026-09-12",
            estimated_amount=2000), "ESCALATE"),
    # G07 incident outside policy period -> C1 -> ESCALATE
    (_claim(claim_id="CLM-G07", policy_number="POL-1002",
            incident_date="2026-08-15", reported_date="2026-08-20",
            estimated_amount=1500), "ESCALATE"),
    # G08 below deductible (400 < 500) -> C4 -> ADJUSTER_REVIEW
    (_claim(claim_id="CLM-G08", policy_number="POL-1001",
            incident_date="2026-09-10", reported_date="2026-09-12",
            estimated_amount=400), "ADJUSTER_REVIEW"),
    # G09 exceeds limit (15000 > 10000) -> C4 -> ADJUSTER_REVIEW
    (_claim(claim_id="CLM-G09", policy_number="POL-1004", claim_type="property",
            incident_date="2026-09-10", reported_date="2026-09-12",
            estimated_amount=15000), "ADJUSTER_REVIEW"),
    # G10 duplicate of history entry (POL-1001, 2026-03-14) -> C5 -> ADJUSTER_REVIEW
    (_claim(claim_id="CLM-G10", policy_number="POL-1001",
            incident_date="2026-03-14", reported_date="2026-03-20",
            estimated_amount=2000), "ADJUSTER_REVIEW"),
    # G11 theft without police report -> C5 -> ADJUSTER_REVIEW
    (_claim(claim_id="CLM-G11", policy_number="POL-1001", claim_type="theft",
            incident_date="2026-09-05", reported_date="2026-09-06",
            estimated_amount=3000), "ADJUSTER_REVIEW"),
    # G12 estimate just below auto-approval threshold (950 in [900,1000)) -> C5 -> ADJUSTER_REVIEW
    (_claim(claim_id="CLM-G12", policy_number="POL-1001",
            incident_date="2026-09-08", reported_date="2026-09-09",
            estimated_amount=950), "ADJUSTER_REVIEW"),
    # G13 malformed incident date -> C1 data flag -> ESCALATE
    (_claim(claim_id="CLM-G13", policy_number="POL-1001",
            incident_date="not-a-date", reported_date="2026-09-10",
            estimated_amount=2000), "ESCALATE"),
    # G14 late + injury inside period -> C2 + C3 -> ESCALATE (strongest first)
    (_claim(claim_id="CLM-G14", policy_number="POL-1002",
            incident_date="2026-04-01", reported_date="2026-05-20",
            estimated_amount=5000, injury_reported=True), "ESCALATE"),
    # G15 theft WITH police report, otherwise clean -> FAST_TRACK
    (_claim(claim_id="CLM-G15", policy_number="POL-1004", claim_type="theft",
            incident_date="2026-09-02", reported_date="2026-09-03",
            estimated_amount=2500, police_report_id="PR-9"), "FAST_TRACK"),
]


def golden_payload() -> dict:
    return {"claims": [claim for claim, _ in GOLDEN]}


def expected_dispositions() -> dict[str, str]:
    return {claim["claim_id"]: expected for claim, expected in GOLDEN}
