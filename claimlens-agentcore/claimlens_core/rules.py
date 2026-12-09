"""C1–C5 deterministic coverage rule engine.

Every threshold comes from the versioned rule file
(rules/coverage-rules.txt) — a coverage-guide update is a data change,
not a code change. The engine flags only; it never decides wording and
never executes actions. Disposition is a separate pure function
(decider.py). Flags are returned strongest first: C1 > C3 > C5 > C2 > C4.
"""

from __future__ import annotations

from dataclasses import dataclass
from datetime import date
from pathlib import Path

from .models import CoverageCode, Enrichment, FlagKind, FnolRecord, RuleFlag

STRENGTH: dict[CoverageCode, int] = {
    CoverageCode.C1: 0,
    CoverageCode.C3: 1,
    CoverageCode.C5: 2,
    CoverageCode.C2: 3,
    CoverageCode.C4: 4,
}


@dataclass(frozen=True)
class RuleConfig:
    version: str
    late_report_days: int
    auto_approval_threshold: float
    near_threshold_band_pct: float


def load_rules(path: str | Path) -> RuleConfig:
    values: dict[str, str] = {}
    for raw in Path(path).read_text(encoding="utf-8").splitlines():
        line = raw.strip()
        if not line or line.startswith("#") or "=" not in line:
            continue
        key, _, value = line.partition("=")
        values[key.strip()] = value.strip()
    return RuleConfig(
        version=values["version"],
        late_report_days=int(values["late_report_days"]),
        auto_approval_threshold=float(values["auto_approval_threshold"]),
        near_threshold_band_pct=float(values["near_threshold_band_pct"]),
    )


def _parse_date(value: str | None) -> date | None:
    if value is None:
        return None
    try:
        return date.fromisoformat(value)
    except ValueError:
        return None


class RuleEngine:
    def __init__(self, config: RuleConfig) -> None:
        self._config = config

    @property
    def config(self) -> RuleConfig:
        return self._config

    def evaluate(self, record: FnolRecord, enrichment: Enrichment) -> list[RuleFlag]:
        cfg = self._config
        flags: list[RuleFlag] = []

        # C1 — data integrity (malformed values became data issues at parse)
        for issue in record.data_issues:
            flags.append(
                RuleFlag(code=CoverageCode.C1, kind=FlagKind.DATA_INVALID, detail=issue)
            )

        incident = _parse_date(record.incident_date)
        reported = _parse_date(record.reported_date)
        if incident is not None and reported is not None and reported < incident:
            flags.append(
                RuleFlag(
                    code=CoverageCode.C1,
                    kind=FlagKind.DATA_INVALID,
                    detail=f"reported_date {record.reported_date} is before incident_date {record.incident_date}",
                )
            )

        # C1 — coverage
        policy = enrichment.policy
        if not enrichment.policy_found or policy is None:
            flags.append(
                RuleFlag(
                    code=CoverageCode.C1,
                    kind=FlagKind.POLICY_NOT_FOUND,
                    detail=f"policy {record.policy_number} not found in policy store",
                )
            )
        elif policy.status != "active":
            flags.append(
                RuleFlag(
                    code=CoverageCode.C1,
                    kind=FlagKind.POLICY_INACTIVE,
                    detail=f"policy {policy.policy_number} status is '{policy.status}'",
                )
            )
        elif incident is not None:
            start = _parse_date(policy.period_start)
            end = _parse_date(policy.period_end)
            if start is not None and end is not None and not (start <= incident <= end):
                flags.append(
                    RuleFlag(
                        code=CoverageCode.C1,
                        kind=FlagKind.OUTSIDE_PERIOD,
                        detail=(
                            f"incident {record.incident_date} outside policy period "
                            f"{policy.period_start}..{policy.period_end}"
                        ),
                    )
                )

        # C2 — timeliness
        if incident is not None and reported is not None:
            days = (reported - incident).days
            if days > cfg.late_report_days:
                flags.append(
                    RuleFlag(
                        code=CoverageCode.C2,
                        kind=FlagKind.LATE_REPORT,
                        detail=f"reported {days} days after incident (limit {cfg.late_report_days})",
                    )
                )

        # C3 — injury always routes to a human specialist
        if record.injury_reported:
            flags.append(
                RuleFlag(
                    code=CoverageCode.C3,
                    kind=FlagKind.INJURY,
                    detail="injury reported; injury claims are never auto-handled",
                )
            )

        # C4 — amount vs deductible / limit (needs a known policy)
        amount = record.estimated_amount
        if policy is not None and amount is not None:
            if amount <= policy.deductible:
                flags.append(
                    RuleFlag(
                        code=CoverageCode.C4,
                        kind=FlagKind.BELOW_DEDUCTIBLE,
                        detail=f"estimate {amount:.2f} at or below deductible {policy.deductible:.2f}",
                    )
                )
            elif amount > policy.limit:
                flags.append(
                    RuleFlag(
                        code=CoverageCode.C4,
                        kind=FlagKind.EXCEEDS_LIMIT,
                        detail=f"estimate {amount:.2f} exceeds policy limit {policy.limit:.2f}",
                    )
                )

        # C5 — fraud indicators
        if incident is not None and any(
            h.incident_date == record.incident_date for h in enrichment.history
        ):
            flags.append(
                RuleFlag(
                    code=CoverageCode.C5,
                    kind=FlagKind.DUPLICATE_CLAIM,
                    detail=f"policy {record.policy_number} already has a claim for incident date {record.incident_date}",
                )
            )
        if record.claim_type.strip().lower() == "theft" and not record.police_report_id:
            flags.append(
                RuleFlag(
                    code=CoverageCode.C5,
                    kind=FlagKind.THEFT_NO_POLICE_REPORT,
                    detail="theft claim with no police report on file",
                )
            )
        if amount is not None:
            band_low = cfg.auto_approval_threshold * (1 - cfg.near_threshold_band_pct / 100.0)
            if band_low <= amount < cfg.auto_approval_threshold:
                flags.append(
                    RuleFlag(
                        code=CoverageCode.C5,
                        kind=FlagKind.NEAR_THRESHOLD,
                        detail=(
                            f"estimate {amount:.2f} sits just below the auto-approval "
                            f"threshold {cfg.auto_approval_threshold:.2f} (possible splitting)"
                        ),
                    )
                )

        flags.sort(key=lambda f: (STRENGTH[f.code], f.kind.value))
        return flags
