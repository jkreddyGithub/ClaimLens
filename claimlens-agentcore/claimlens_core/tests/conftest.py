from pathlib import Path

import pytest

from claimlens_core import (
    Enrichment,
    FnolRecord,
    HistoryEntry,
    Policy,
    RuleEngine,
    load_rules,
)

ROOT = Path(__file__).resolve().parents[2]

POLICY = Policy(
    policy_number="POL-1001",
    status="active",
    period_start="2026-01-01",
    period_end="2026-12-31",
    deductible=500.0,
    limit=50000.0,
    holder_name="Synthetic Holder One",
)


@pytest.fixture()
def engine() -> RuleEngine:
    return RuleEngine(load_rules(ROOT / "rules" / "coverage-rules.txt"))


def make_record(**overrides) -> FnolRecord:
    base = dict(
        claim_id="CLM-T1",
        policy_number="POL-1001",
        incident_date="2026-10-02",
        reported_date="2026-10-05",
        claim_type="water_damage",
        description="test claim",
        estimated_amount=3000.0,
        injury_reported=False,
        third_party_involved=False,
        police_report_id=None,
        data_issues=(),
    )
    base.update(overrides)
    return FnolRecord(**base)


def make_enrichment(policy=POLICY, history=()) -> Enrichment:
    return Enrichment(
        policy_found=policy is not None,
        policy=policy,
        history=tuple(history),
        missing=() if policy is not None else ("policy:POL-1001",),
    )
