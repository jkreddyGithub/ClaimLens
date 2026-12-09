"""Ports for ClaimLens core, as typing.Protocol interfaces.

Adapters live in claimlens_core.adapters (in-memory), claimlens_rag,
claimlens_mcp and claimlens_agents. Core depends only on these protocols
— zero AI-framework imports (Constitution Principle 7).
"""

from __future__ import annotations

from typing import Protocol

from .models import (
    AuditEvent,
    ClaimCase,
    Explanation,
    FnolRecord,
    HistoryEntry,
    Passage,
    Policy,
    RuleFlag,
)


class PolicyStore(Protocol):
    def get_policy(self, policy_number: str) -> Policy | None: ...


class ClaimHistory(Protocol):
    def history_for(self, policy_number: str) -> list[HistoryEntry]: ...


class RagPort(Protocol):
    def retrieve(self, query: str, k: int = 3) -> list[Passage]: ...


class ExplainerPort(Protocol):
    """The model boundary. Implementations receive the already-computed
    flags and retrieved passages; the return type (Explanation) has no
    disposition field, so a model can never decide."""

    def explain(
        self,
        *,
        record: FnolRecord,
        flags: list[RuleFlag],
        passages: list[Passage],
    ) -> Explanation: ...


class CaseStore(Protocol):
    def save(self, case: ClaimCase) -> None: ...

    def get(self, claim_id: str) -> ClaimCase | None: ...

    def by_run(self, run_id: str) -> list[ClaimCase]: ...


class AuditLog(Protocol):
    def append(self, run_id: str, claim_id: str, stage: str, detail: str) -> None: ...

    def events(self, run_id: str) -> list[AuditEvent]: ...


class ActionExecutor(Protocol):
    """Executes the proposed simulator action for an approved case.
    Must refuse unless status is APPROVED and the approval fingerprint
    still matches the record; must be idempotent."""

    def execute(self, case: ClaimCase) -> bool: ...
