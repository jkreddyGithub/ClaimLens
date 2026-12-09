"""LangGraph triage graph + service (T016, T018).

    intake -> enrich -> validate -> review -> approval_gate -> END
    approval re-enters at action (START routes on the decision field)

The case store is the system of record; graph state carries ids and
small values only (Plan decision 5). Every node transition appends to
the audit log (Principle 4). The approval gate binds the human's
decision to the SHA-256 fingerprint of the exact record reviewed: if
the record changed since review, approval is refused (void).
"""

from __future__ import annotations

import uuid
from dataclasses import dataclass, field
from typing import Any, TypedDict

from langgraph.graph import END, START, StateGraph

from claimlens_core import (
    ActionExecutor,
    AuditLog,
    CaseStore,
    ClaimCase,
    ClaimHistory,
    CoverageCode,
    Enrichment,
    ExplainerPort,
    PolicyStore,
    ProposedAction,
    RagPort,
    RuleEngine,
    claim_fingerprint,
    decide,
    parse_batch,
)

_CODE_QUERIES = {
    CoverageCode.C1: "coverage active policy period not found",
    CoverageCode.C2: "late reporting timeliness thirty days",
    CoverageCode.C3: "injury claim specialist handling escalation",
    CoverageCode.C4: "estimate deductible limit amount routing",
    CoverageCode.C5: "fraud indicators duplicate claim theft police report threshold",
}
_CLEAN_QUERY = "fast-track criteria active policy timely no injury"


class TriageState(TypedDict, total=False):
    run_id: str
    payload: dict[str, Any] | None
    claim_ids: list[str]
    decided_claim_id: str | None
    decision: str | None  # "APPROVE" | "REJECT" on resume


@dataclass
class TriageDeps:
    case_store: CaseStore
    audit: AuditLog
    engine: RuleEngine
    policy_store: PolicyStore
    history: ClaimHistory
    rag: RagPort
    explainer: ExplainerPort
    executor: ActionExecutor


@dataclass
class TriageService:
    deps: TriageDeps
    _graph: Any = field(init=False, repr=False)

    def __post_init__(self) -> None:
        self._graph = _build_graph(self.deps)

    # -- public API -----------------------------------------------------
    def start_run(self, payload: dict[str, Any], run_id: str | None = None) -> str:
        rid = run_id or f"run-{uuid.uuid4().hex[:12]}"
        self._graph.invoke(
            {"run_id": rid, "payload": payload, "claim_ids": [], "decision": None}
        )
        return rid

    def decide(self, claim_id: str, decision: str) -> dict[str, Any]:
        """Record a human decision and re-enter the graph at action."""
        d = self.deps
        case = d.case_store.get(claim_id)
        if case is None:
            return {"ok": False, "reason": f"unknown claim {claim_id}"}
        if case.status == "EXECUTED":
            return {"ok": False, "reason": "claim already executed"}
        if case.status != "AWAITING_APPROVAL" or case.proposed_action is None:
            return {
                "ok": False,
                "reason": f"claim is {case.status}, not awaiting approval",
            }
        if decision == "APPROVE":
            current_fp = claim_fingerprint(case.record)
            if current_fp != case.proposed_action.fingerprint:
                d.audit.append(
                    case.run_id, claim_id, "approval",
                    "REFUSED: record changed since review — approval void "
                    f"(proposed {case.proposed_action.fingerprint[:12]}…, "
                    f"current {current_fp[:12]}…)",
                )
                return {
                    "ok": False,
                    "reason": "record changed since review; approval void",
                }
            case.approved_fingerprint = current_fp
            case.status = "APPROVED"
            d.case_store.save(case)
            d.audit.append(
                case.run_id, claim_id, "approval",
                f"approved by human; fingerprint {current_fp[:12]}…",
            )
        elif decision == "REJECT":
            d.audit.append(case.run_id, claim_id, "approval", "rejected by human")
        else:
            return {"ok": False, "reason": f"unknown decision {decision!r}"}
        self._graph.invoke(
            {
                "run_id": case.run_id,
                "payload": None,
                "claim_ids": [claim_id],
                "decided_claim_id": claim_id,
                "decision": decision,
            }
        )
        updated = d.case_store.get(claim_id)
        assert updated is not None
        return {"ok": True, "status": updated.status}

    def get_claim(self, claim_id: str) -> ClaimCase | None:
        return self.deps.case_store.get(claim_id)

    def claims_for_run(self, run_id: str) -> list[ClaimCase]:
        return self.deps.case_store.by_run(run_id)

    def audit_events(self, run_id: str) -> list[dict[str, Any]]:
        return [e.model_dump(mode="json") for e in self.deps.audit.events(run_id)]

    def mermaid(self) -> str:
        try:
            return self._graph.get_graph().draw_mermaid()
        except Exception:
            return (
                "graph TD\n"
                "  intake --> enrich --> validate --> review --> approval_gate\n"
                "  approval_gate -. human approves/rejects .-> action\n"
            )


def _build_graph(d: TriageDeps) -> Any:
    def intake(state: TriageState) -> dict[str, Any]:
        run_id = state["run_id"]
        records = parse_batch(state.get("payload") or {})
        claim_ids: list[str] = []
        for record in records:
            case = ClaimCase(run_id=run_id, record=record)
            d.case_store.save(case)
            claim_ids.append(record.claim_id)
            detail = "case created"
            if record.data_issues:
                detail += f"; data issues: {'; '.join(record.data_issues)}"
            d.audit.append(run_id, record.claim_id, "intake", detail)
        return {"claim_ids": claim_ids}

    def enrich(state: TriageState) -> dict[str, Any]:
        for claim_id in state["claim_ids"]:
            case = _must_get(d, claim_id)
            policy = d.policy_store.get_policy(case.record.policy_number)
            history = d.history.history_for(case.record.policy_number)
            case.enrichment = Enrichment(
                policy_found=policy is not None,
                policy=policy,
                history=tuple(history),
                missing=() if policy is not None else ("policy",),
            )
            case.partial = policy is None
            case.status = "ENRICHED"
            d.case_store.save(case)
            d.audit.append(
                case.run_id, claim_id, "enrich",
                "policy found" if policy else "policy NOT found — partial",
            )
        return {}

    def validate(state: TriageState) -> dict[str, Any]:
        for claim_id in state["claim_ids"]:
            case = _must_get(d, claim_id)
            assert case.enrichment is not None
            case.flags = tuple(d.engine.evaluate(case.record, case.enrichment))
            case.status = "VALIDATED"
            d.case_store.save(case)
            summary = ", ".join(f.code.value for f in case.flags) or "no flags"
            d.audit.append(case.run_id, claim_id, "validate", summary)
        return {}

    def review(state: TriageState) -> dict[str, Any]:
        for claim_id in state["claim_ids"]:
            case = _must_get(d, claim_id)
            case.disposition = decide(list(case.flags))
            if case.flags:
                queries = {_CODE_QUERIES[f.code] for f in case.flags}
            else:
                queries = {_CLEAN_QUERY}
            passages = []
            seen: set[str] = set()
            for query in sorted(queries):
                for passage in d.rag.retrieve(query, k=2):
                    if passage.source_id not in seen:
                        seen.add(passage.source_id)
                        passages.append(passage)
            explanation = d.explainer.explain(
                record=case.record, flags=list(case.flags), passages=passages
            )
            case.explanation = explanation.text
            case.citations = explanation.citations
            case.status = "REVIEWED"
            d.case_store.save(case)
            assert case.disposition is not None
            d.audit.append(
                case.run_id, claim_id, "review",
                f"disposition {case.disposition.value}; "
                f"citations {list(case.citations)}",
            )
        return {}

    def approval_gate(state: TriageState) -> dict[str, Any]:
        for claim_id in state["claim_ids"]:
            case = _must_get(d, claim_id)
            fingerprint = claim_fingerprint(case.record)
            kind = (
                "simulator_payment"
                if case.disposition is not None
                and case.disposition.value == "FAST_TRACK"
                else "simulator_reserve"
            )
            case.proposed_action = ProposedAction(
                kind=kind,
                amount=case.record.estimated_amount or 0.0,
                fingerprint=fingerprint,
            )
            case.status = "AWAITING_APPROVAL"
            d.case_store.save(case)
            d.audit.append(
                case.run_id, claim_id, "approval_gate",
                f"proposed {kind} bound to fingerprint {fingerprint[:12]}…",
            )
        return {}

    def action(state: TriageState) -> dict[str, Any]:
        claim_id = state.get("decided_claim_id")
        if claim_id is None:
            return {}
        case = _must_get(d, claim_id)
        if state.get("decision") == "REJECT":
            if case.status != "EXECUTED":
                case.status = "REJECTED"
                d.case_store.save(case)
            d.audit.append(
                case.run_id, claim_id, "action", "rejected — never executes"
            )
            return {}
        executed = d.executor.execute(case)
        d.case_store.save(case)
        d.audit.append(
            case.run_id, claim_id, "action",
            "executed (simulator)" if executed
            else f"execution refused; status {case.status}",
        )
        return {}

    def route(state: TriageState) -> str:
        return "action" if state.get("decision") else "intake"

    builder = StateGraph(TriageState)
    for name, fn in (
        ("intake", intake),
        ("enrich", enrich),
        ("validate", validate),
        ("review", review),
        ("approval_gate", approval_gate),
        ("action", action),
    ):
        builder.add_node(name, fn)
    builder.add_conditional_edges(START, route, ["intake", "action"])
    builder.add_edge("intake", "enrich")
    builder.add_edge("enrich", "validate")
    builder.add_edge("validate", "review")
    builder.add_edge("review", "approval_gate")
    builder.add_edge("approval_gate", END)
    builder.add_edge("action", END)
    return builder.compile()


def _must_get(d: TriageDeps, claim_id: str) -> ClaimCase:
    case = d.case_store.get(claim_id)
    if case is None:
        raise KeyError(f"claim {claim_id} missing from case store")
    return case
