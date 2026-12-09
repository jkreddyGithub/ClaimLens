"""Handler tests: the invocation dispatch exercised directly, with
local wiring (in-process stores + local RAG + stub explainer) — the
same code path the AgentCore entrypoint calls in local mode."""

from __future__ import annotations

import pytest

from claimlens_agentcore import build_handler


@pytest.fixture(scope="module")
def handler():
    return build_handler(tools="local")


def test_health_reports_offline_wiring(handler):
    out = handler.invoke({"action": "health"})
    assert out["ok"] is True
    assert out["edition"] == "agentcore"
    assert out["wiring"]["provider"] == "stub"
    assert out["wiring"]["tools"] == "local"


def test_run_sample_tallies(handler):
    out = handler.invoke({"action": "run_sample"})
    assert out["ok"] is True
    assert out["tallies"] == {
        "FAST_TRACK": 1,
        "ADJUSTER_REVIEW": 3,
        "ESCALATE": 1,
        "flagged": 4,
        "partial": 1,
    }
    handler.invoke({"action": "claims", "run_id": out["run_id"]})


def test_claims_carry_citations(handler):
    run = handler.invoke({"action": "run_sample"})
    out = handler.invoke({"action": "claims", "run_id": run["run_id"]})
    assert out["ok"] is True
    assert len(out["claims"]) == 5
    assert all(c["citations"] for c in out["claims"])


def test_approve_executes_once_second_refused(handler):
    run = handler.invoke({"action": "run_sample"})
    first = handler.invoke({"action": "approve", "claim_id": "CLM-S9"})
    assert first == {"ok": True, "claim_id": "CLM-S9", "status": "EXECUTED"}
    second = handler.invoke({"action": "approve", "claim_id": "CLM-S9"})
    assert second["ok"] is False
    claim = handler.invoke({"action": "claim", "claim_id": "CLM-S9"})
    assert claim["claim"]["executed"] is True


def test_reject_never_executes(handler):
    handler.invoke({"action": "run_sample"})
    out = handler.invoke({"action": "reject", "claim_id": "CLM-S5"})
    assert out == {"ok": True, "claim_id": "CLM-S5", "status": "REJECTED"}
    claim = handler.invoke({"action": "claim", "claim_id": "CLM-S5"})
    assert claim["claim"]["executed"] is False


def test_audit_count_for_scripted_sequence(handler):
    run = handler.invoke({"action": "run_sample"})
    run_id = run["run_id"]
    handler.invoke({"action": "approve", "claim_id": "CLM-S9"})
    handler.invoke({"action": "approve", "claim_id": "CLM-S9"})  # refused
    handler.invoke({"action": "reject", "claim_id": "CLM-S5"})
    audit = handler.invoke({"action": "audit", "run_id": run_id})
    # 5 claims x 5 stages (intake/enrich/validate/review/approval_gate)
    # + approval + action for the approve, + approval + action for the
    # reject = 29. Identical to the other editions' live smoke.
    assert audit["count"] == 29


def test_unknown_action_and_unknown_claim(handler):
    assert handler.invoke({"action": "nope"})["ok"] is False
    assert handler.invoke({"action": "approve", "claim_id": "CLM-X"})["ok"] is False


def test_payload_with_claims_and_no_action_is_a_run(handler):
    out = handler.invoke(
        {
            "claims": [
                {
                    "claim_id": "CLM-P1", "policy_number": "POL-1001",
                    "incident_date": "2026-09-10", "reported_date": "2026-09-12",
                    "claim_type": "auto", "estimated_amount": 2500,
                    "injury_reported": False, "third_party_involved": False,
                    "police_report_id": None, "description": "clean",
                }
            ]
        }
    )
    assert out["ok"] is True
    assert out["tallies"]["FAST_TRACK"] == 1


def test_entrypoint_module_imports_without_building_service():
    import claimlens_agentcore.app as app_module

    assert app_module._handler is None  # lazy: import has no side effects
    assert app_module.app is not None
