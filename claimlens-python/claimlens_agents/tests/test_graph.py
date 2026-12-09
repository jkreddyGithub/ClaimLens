"""LangGraph flow tests (T018): full run, approval re-entry, the
fingerprint void, and explainer behavior — all with local ports and
the deterministic stub explainer."""

import json
from pathlib import Path

import pytest

from claimlens_agents import StubExplainer, TriageDeps, TriageService, build_explainer
from claimlens_agents.explainer import LangChainExplainer
from claimlens_core import (
    Disposition,
    InMemoryAuditLog,
    InMemoryCaseStore,
    InMemoryClaimHistory,
    InMemoryPolicyStore,
    RuleEngine,
    SimulatorExecutor,
    load_rules,
)
from claimlens_rag import CoverageGuideRag

ROOT = Path(__file__).resolve().parents[2]
DATA = ROOT / "data"


@pytest.fixture(scope="module")
def rag():
    return CoverageGuideRag()


@pytest.fixture()
def service(rag):
    deps = TriageDeps(
        case_store=InMemoryCaseStore(),
        audit=InMemoryAuditLog(),
        engine=RuleEngine(load_rules(ROOT / "rules" / "coverage-rules.txt")),
        policy_store=InMemoryPolicyStore.from_file(DATA / "policies.json"),
        history=InMemoryClaimHistory.from_file(DATA / "claim_history.json"),
        rag=rag,
        explainer=StubExplainer(),
        executor=SimulatorExecutor(),
    )
    return TriageService(deps)


def _mixed() -> dict:
    return json.loads((DATA / "sample_mixed.json").read_text())


def _executed_ids(service) -> list[str]:
    return [
        c.record.claim_id
        for c in service.deps.case_store._cases.values()
        if c.executed
    ]


def test_full_flow_dispositions_and_citations(service):
    run_id = service.start_run(_mixed(), run_id="run-test")
    cases = {c.record.claim_id: c for c in service.claims_for_run(run_id)}
    assert cases["CLM-S9"].disposition == Disposition.FAST_TRACK
    assert cases["CLM-S5"].disposition == Disposition.ADJUSTER_REVIEW
    assert cases["CLM-S6"].disposition == Disposition.ADJUSTER_REVIEW
    assert cases["CLM-S7"].disposition == Disposition.ADJUSTER_REVIEW
    assert cases["CLM-S8"].disposition == Disposition.ESCALATE
    for case in cases.values():
        assert case.status == "AWAITING_APPROVAL"
        assert case.explanation
        assert len(case.citations) >= 1
        assert case.proposed_action is not None
    assert cases["CLM-S8"].partial is True


def test_audit_has_every_node_transition(service):
    service.start_run(_mixed(), run_id="run-audit")
    events = service.audit_events("run-audit")
    stages = {e["stage"] for e in events}
    assert {"intake", "enrich", "validate", "review", "approval_gate"} <= stages
    assert len(events) == 25  # 5 stages x 5 claims


def test_approve_executes_once_second_refused(service):
    service.start_run(_mixed(), run_id="run-approve")
    result = service.decide("CLM-S9", "APPROVE")
    assert result == {"ok": True, "status": "EXECUTED"}
    assert _executed_ids(service) == ["CLM-S9"]
    assert service.get_claim("CLM-S9").execution_count == 1
    again = service.decide("CLM-S9", "APPROVE")
    assert again["ok"] is False
    assert service.get_claim("CLM-S9").execution_count == 1


def test_reject_never_executes(service):
    service.start_run(_mixed(), run_id="run-reject")
    result = service.decide("CLM-S5", "REJECT")
    assert result["ok"] is True
    case = service.get_claim("CLM-S5")
    assert case.status == "REJECTED"
    assert _executed_ids(service) == []


def test_resume_does_not_rerun_intake(service):
    service.start_run(_mixed(), run_id="run-resume")
    service.decide("CLM-S9", "APPROVE")
    events = service.audit_events("run-resume")
    intake_for_s9 = [
        e for e in events if e["stage"] == "intake" and e["claim_id"] == "CLM-S9"
    ]
    assert len(intake_for_s9) == 1
    stages = [e["stage"] for e in events]
    assert "approval" in stages and "action" in stages


def test_changed_record_voids_approval(service):
    service.start_run(_mixed(), run_id="run-void")
    case = service.get_claim("CLM-S9")
    case.record = case.record.model_copy(update={"estimated_amount": 1200.0})
    service.deps.case_store.save(case)
    result = service.decide("CLM-S9", "APPROVE")
    assert result["ok"] is False
    assert "void" in result["reason"]
    assert _executed_ids(service) == []
    assert service.get_claim("CLM-S9").status == "AWAITING_APPROVAL"


def test_mermaid_diagram_served(service):
    diagram = service.mermaid()
    assert "intake" in diagram and "approval_gate" in diagram


def test_explanation_type_has_no_disposition_field():
    from claimlens_core import Explanation

    assert "disposition" not in Explanation.model_fields


class _FakeMessage:
    def __init__(self, content: str) -> None:
        self.content = content


class _FakeChatModel:
    def __init__(self, reply: str) -> None:
        self._reply = reply

    def invoke(self, prompt: str) -> _FakeMessage:
        return _FakeMessage(self._reply)


def test_langchain_explainer_filters_citations_to_retrieved():
    from claimlens_core import FnolRecord, Passage

    explainer = LangChainExplainer(
        _FakeChatModel("Because the guide says so.\nCITATIONS: injury, made-up-source")
    )
    record = FnolRecord.model_validate(
        {
            "claim_id": "CLM-X", "policy_number": "POL-1001",
            "incident_date": "2026-09-01", "reported_date": "2026-09-03",
            "claim_type": "auto", "estimated_amount": 100,
            "injury_reported": True, "third_party_involved": False,
            "police_report_id": None, "description": "x",
        }
    )
    passages = [Passage(source_id="injury", title="Injury", text="...")]
    out = explainer.explain(record=record, flags=[], passages=passages)
    assert out.citations == ("injury",)


def test_provider_factory_defaults_to_stub_and_rejects_unknown():
    assert isinstance(build_explainer(), StubExplainer)
    with pytest.raises(RuntimeError):
        build_explainer("bogus-provider")
    with pytest.raises(RuntimeError):
        build_explainer("anthropic")  # package/key unavailable -> honest error
