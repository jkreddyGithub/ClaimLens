"""ClaimLens core domain models.

Framework-free (Pydantic only). Models that cross the store boundary are
JSON-serializable; value objects are frozen. The Explanation type
deliberately has NO disposition field — the LLM can never carry or change
a decision (Constitution Principle 1).
"""

from __future__ import annotations

import enum

from pydantic import BaseModel, ConfigDict


class CoverageCode(str, enum.Enum):
    C1 = "C1"  # coverage
    C2 = "C2"  # timeliness
    C3 = "C3"  # injury
    C4 = "C4"  # amount
    C5 = "C5"  # fraud indicators


class FlagKind(str, enum.Enum):
    POLICY_INACTIVE = "policy_inactive"
    POLICY_NOT_FOUND = "policy_not_found"
    OUTSIDE_PERIOD = "outside_period"
    DATA_INVALID = "data_invalid"
    LATE_REPORT = "late_report"
    INJURY = "injury"
    BELOW_DEDUCTIBLE = "below_deductible"
    EXCEEDS_LIMIT = "exceeds_limit"
    DUPLICATE_CLAIM = "duplicate_claim"
    THEFT_NO_POLICE_REPORT = "theft_no_police_report"
    NEAR_THRESHOLD = "near_threshold"


class Disposition(str, enum.Enum):
    FAST_TRACK = "FAST_TRACK"
    ADJUSTER_REVIEW = "ADJUSTER_REVIEW"
    ESCALATE = "ESCALATE"


class RuleFlag(BaseModel):
    model_config = ConfigDict(frozen=True)

    code: CoverageCode
    kind: FlagKind
    detail: str


class FnolRecord(BaseModel):
    """One parsed FNOL claim. Malformed source values are normalized to
    None and recorded in data_issues (they become C1 data flags in the
    engine — never a parse abort)."""

    model_config = ConfigDict(frozen=True)

    claim_id: str
    policy_number: str
    incident_date: str | None  # ISO date, None when malformed
    reported_date: str | None
    claim_type: str
    description: str
    estimated_amount: float | None
    injury_reported: bool
    third_party_involved: bool
    police_report_id: str | None
    data_issues: tuple[str, ...] = ()


class Policy(BaseModel):
    model_config = ConfigDict(frozen=True)

    policy_number: str
    status: str  # "active" / "inactive"
    period_start: str  # ISO date
    period_end: str  # ISO date
    deductible: float
    limit: float
    holder_name: str = ""


class HistoryEntry(BaseModel):
    model_config = ConfigDict(frozen=True)

    claim_id: str
    policy_number: str
    incident_date: str  # ISO date
    claim_type: str
    status: str


class Enrichment(BaseModel):
    model_config = ConfigDict(frozen=True)

    policy_found: bool
    policy: Policy | None
    history: tuple[HistoryEntry, ...] = ()
    missing: tuple[str, ...] = ()  # names of missing references (partial)


class ProposedAction(BaseModel):
    model_config = ConfigDict(frozen=True)

    kind: str  # "simulator_payment" or "simulator_reserve"
    amount: float
    fingerprint: str  # SHA-256 of the claim record at proposal time


class Explanation(BaseModel):
    """Explainer output. NOTE: no disposition field, by design."""

    model_config = ConfigDict(frozen=True)

    text: str
    citations: tuple[str, ...] = ()  # coverage-guide source ids


class Passage(BaseModel):
    model_config = ConfigDict(frozen=True)

    source_id: str
    title: str
    text: str
    score: float = 0.0


class AuditEvent(BaseModel):
    model_config = ConfigDict(frozen=True)

    seq: int
    run_id: str
    claim_id: str
    stage: str
    detail: str
    at: str  # ISO timestamp


class ClaimCase(BaseModel):
    """The mutable per-claim aggregate held by the CaseStore (the system
    of record). Graph state carries only ids; this record carries data."""

    run_id: str
    record: FnolRecord
    enrichment: Enrichment | None = None
    flags: tuple[RuleFlag, ...] = ()
    disposition: Disposition | None = None
    explanation: str | None = None
    citations: tuple[str, ...] = ()
    partial: bool = False
    status: str = "RECEIVED"  # RECEIVED/ENRICHED/VALIDATED/REVIEWED/AWAITING_APPROVAL/APPROVED/REJECTED/EXECUTED
    proposed_action: ProposedAction | None = None
    approved_fingerprint: str | None = None
    executed: bool = False
    execution_count: int = 0


class ClaimView(BaseModel):
    """Read model returned by the API."""

    model_config = ConfigDict(frozen=True)

    claim_id: str
    policy_number: str
    claim_type: str
    partial: bool
    flags: tuple[RuleFlag, ...]
    disposition: Disposition | None
    explanation: str | None
    citations: tuple[str, ...]
    status: str
    executed: bool


def to_view(case: ClaimCase) -> ClaimView:
    return ClaimView(
        claim_id=case.record.claim_id,
        policy_number=case.record.policy_number,
        claim_type=case.record.claim_type,
        partial=case.partial,
        flags=case.flags,
        disposition=case.disposition,
        explanation=case.explanation,
        citations=case.citations,
        status=case.status,
        executed=case.executed,
    )
