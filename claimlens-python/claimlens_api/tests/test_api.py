"""API tests (T021) via FastAPI TestClient with a local-wired service."""

import json
from pathlib import Path

import pytest
from fastapi.testclient import TestClient

from claimlens_agents import StubExplainer, TriageDeps, TriageService
from claimlens_api import create_app
from claimlens_core import (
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
def client():
    deps = TriageDeps(
        case_store=InMemoryCaseStore(),
        audit=InMemoryAuditLog(),
        engine=RuleEngine(load_rules(ROOT / "rules" / "coverage-rules.txt")),
        policy_store=InMemoryPolicyStore.from_file(DATA / "policies.json"),
        history=InMemoryClaimHistory.from_file(DATA / "claim_history.json"),
        rag=CoverageGuideRag(),
        explainer=StubExplainer(),
        executor=SimulatorExecutor(),
    )
    return TestClient(create_app(TriageService(deps)))


def test_health(client):
    res = client.get("/health")
    assert res.status_code == 200
    assert res.json()["status"] == "ok"


def test_demo_page(client):
    res = client.get("/")
    assert res.status_code == 200
    assert "ClaimLens" in res.text


def test_sample_run_and_tallies(client):
    res = client.post("/api/runs/sample")
    assert res.status_code == 201
    body = res.json()
    assert body["tallies"] == {
        "FAST_TRACK": 1, "ADJUSTER_REVIEW": 3, "ESCALATE": 1,
        "flagged": 4, "partial": 1,
    }
    claims = client.get(f"/api/runs/{body['run_id']}/claims").json()["claims"]
    assert len(claims) == 5
    by_id = {c["claim_id"]: c for c in claims}
    assert by_id["CLM-S9"]["disposition"] == "FAST_TRACK"
    assert by_id["CLM-S8"]["partial"] is True
    assert all(c["citations"] for c in claims)


def test_custom_run_via_post(client):
    payload = json.loads((DATA / "sample_clean.json").read_text())
    res = client.post("/api/runs", json=payload)
    assert res.status_code == 201
    claims = client.get(f"/api/runs/{res.json()['run_id']}/claims").json()["claims"]
    assert {c["disposition"] for c in claims} == {"FAST_TRACK"}


def test_approve_executes_once_then_conflict(client):
    run_id = client.post("/api/runs/sample").json()["run_id"]
    res = client.post("/api/claims/CLM-S9/approve")
    assert res.status_code == 200
    assert res.json()["status"] == "EXECUTED"
    again = client.post("/api/claims/CLM-S9/approve")
    assert again.status_code == 409
    view = client.get("/api/claims/CLM-S9").json()
    assert view["executed"] is True
    assert run_id  # run id returned for traceability


def test_reject_never_executes(client):
    client.post("/api/runs/sample")
    res = client.post("/api/claims/CLM-S5/reject")
    assert res.status_code == 200
    assert res.json()["status"] == "REJECTED"
    assert client.get("/api/claims/CLM-S5").json()["executed"] is False


def test_unknown_claim_404(client):
    assert client.post("/api/claims/NOPE/approve").status_code == 404
    assert client.get("/api/claims/NOPE").status_code == 404
    assert client.get("/api/runs/nope/claims").status_code == 404


def test_audit_endpoint(client):
    run_id = client.post("/api/runs/sample").json()["run_id"]
    events = client.get(f"/api/audit/{run_id}").json()["events"]
    assert len(events) == 25
    stages = {e["stage"] for e in events}
    assert {"intake", "enrich", "validate", "review", "approval_gate"} <= stages


def test_graph_endpoint(client):
    res = client.get("/api/graph")
    assert res.status_code == 200
    assert "intake" in res.text
