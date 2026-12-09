"""In-memory adapters for the core ports, plus the simulator executor.

The executor is the ONLY mutating action in the system and it sits
behind the approval gate: it refuses unless the case is APPROVED, the
approval fingerprint still matches the record (a changed record voids
the approval), and the case has not already executed (idempotent).
"""

from __future__ import annotations

import json
from pathlib import Path

from .fingerprint import claim_fingerprint
from .models import ClaimCase, HistoryEntry, Policy


class InMemoryPolicyStore:
    def __init__(self, policies: dict[str, Policy]) -> None:
        self._policies = dict(policies)

    def get_policy(self, policy_number: str) -> Policy | None:
        return self._policies.get(policy_number)

    @classmethod
    def from_file(cls, path: str | Path) -> "InMemoryPolicyStore":
        data = json.loads(Path(path).read_text(encoding="utf-8"))
        return cls({p["policy_number"]: Policy(**p) for p in data["policies"]})


class InMemoryClaimHistory:
    def __init__(self, entries: list[HistoryEntry]) -> None:
        self._by_policy: dict[str, list[HistoryEntry]] = {}
        for entry in entries:
            self._by_policy.setdefault(entry.policy_number, []).append(entry)

    def history_for(self, policy_number: str) -> list[HistoryEntry]:
        return list(self._by_policy.get(policy_number, []))

    @classmethod
    def from_file(cls, path: str | Path) -> "InMemoryClaimHistory":
        data = json.loads(Path(path).read_text(encoding="utf-8"))
        return cls([HistoryEntry(**h) for h in data["history"]])


class InMemoryCaseStore:
    """The system of record for claim cases."""

    def __init__(self) -> None:
        self._cases: dict[str, ClaimCase] = {}

    def save(self, case: ClaimCase) -> None:
        self._cases[case.record.claim_id] = case

    def get(self, claim_id: str) -> ClaimCase | None:
        return self._cases.get(claim_id)

    def by_run(self, run_id: str) -> list[ClaimCase]:
        return [c for c in self._cases.values() if c.run_id == run_id]


class SimulatorExecutor:
    """Simulator-only payment/reserve execution behind the human gate."""

    def execute(self, case: ClaimCase) -> bool:
        if case.executed:
            return False  # idempotent: a second execution is refused
        if case.status != "APPROVED":
            return False  # no execution without a human approval
        if case.approved_fingerprint is None:
            return False
        if claim_fingerprint(case.record) != case.approved_fingerprint:
            return False  # record changed after approval -> approval void
        case.executed = True
        case.execution_count += 1
        case.status = "EXECUTED"
        return True
