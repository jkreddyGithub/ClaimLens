"""FNOL batch parser: batch JSON -> FnolRecord list.

Malformed values never abort the parse. A bad date, a negative or
non-numeric amount, or a duplicate claim_id becomes a data issue on the
record, which the rule engine turns into a C1-class data flag.
"""

from __future__ import annotations

from datetime import date
from typing import Any

from .models import FnolRecord


def _clean_date(raw: Any, field: str, issues: list[str]) -> str | None:
    if raw is None or (isinstance(raw, str) and not raw.strip()):
        issues.append(f"{field} is missing")
        return None
    text = str(raw).strip()
    try:
        date.fromisoformat(text)
    except ValueError:
        issues.append(f"{field} is malformed: {raw!r}")
        return None
    return text


def _clean_amount(raw: Any, issues: list[str]) -> float | None:
    if raw is None:
        issues.append("estimated_amount is missing")
        return None
    try:
        amount = float(raw)
    except (TypeError, ValueError):
        issues.append(f"estimated_amount is malformed: {raw!r}")
        return None
    if amount < 0:
        issues.append(f"estimated_amount is negative: {amount}")
        return None
    return amount


def parse_batch(payload: dict[str, Any]) -> list[FnolRecord]:
    raw_claims = payload.get("claims", [])
    records: list[FnolRecord] = []
    seen_ids: dict[str, int] = {}
    for idx, raw in enumerate(raw_claims):
        if not isinstance(raw, dict):
            raw = {}
        issues: list[str] = []
        claim_id = str(raw.get("claim_id") or f"UNKNOWN-{idx + 1}").strip()
        if claim_id in seen_ids:
            issues.append(f"duplicate claim_id '{claim_id}' in batch (first at index {seen_ids[claim_id]})")
        else:
            seen_ids[claim_id] = idx
        records.append(
            FnolRecord(
                claim_id=claim_id,
                policy_number=str(raw.get("policy_number") or "").strip(),
                incident_date=_clean_date(raw.get("incident_date"), "incident_date", issues),
                reported_date=_clean_date(raw.get("reported_date"), "reported_date", issues),
                claim_type=str(raw.get("claim_type") or "").strip(),
                description=str(raw.get("description") or ""),
                estimated_amount=_clean_amount(raw.get("estimated_amount"), issues),
                injury_reported=bool(raw.get("injury_reported", False)),
                third_party_involved=bool(raw.get("third_party_involved", False)),
                police_report_id=(
                    str(raw["police_report_id"]).strip()
                    if raw.get("police_report_id")
                    else None
                ),
                data_issues=tuple(issues),
            )
        )
    return records
