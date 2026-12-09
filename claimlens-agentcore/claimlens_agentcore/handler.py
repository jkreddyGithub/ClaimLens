"""Invocation handler for the AgentCore entrypoint.

The entrypoint (app.py) is a thin shell over this handler: AgentCore
Runtime POSTs the invocation payload to /invocations, the SDK hands
it to the entrypoint function, and the entrypoint returns whatever
this handler returns. Keeping the dispatch here means the exact same
code path is exercised by the local server, the deployed runtime,
and the tests.

Payload contract (JSON object):
  {"action": "run", "claims": [ ...FNOL records... ]}
  {"action": "run_sample"}                       bundled sample batch
  {"action": "claims", "run_id": "..."}           per-claim views
  {"action": "claim", "claim_id": "..."}          one claim view
  {"action": "approve", "claim_id": "..."}        human approval
  {"action": "reject", "claim_id": "..."}         human rejection
  {"action": "audit", "run_id": "..."}            audit trail + count
  {"action": "graph"}                             Mermaid graph
  {"action": "evals_smoke"}                       eval-gate smoke
  {"action": "health"}  (also the no-action default)
A payload with "claims" and no "action" is treated as "run".
Refusals (double approval, changed record, unknown claim) return
{"ok": false, "error": reason} — the AgentCore equivalent of the
FastAPI edition's HTTP 409.
"""

from __future__ import annotations

import json
from typing import Any

from claimlens_agents import TriageService
from claimlens_core import to_view

from .factory import DATA, build_service


class AgentCoreHandler:
    def __init__(self, service: TriageService, wiring: dict[str, Any]) -> None:
        self._service = service
        self._wiring = wiring

    # -- dispatch ------------------------------------------------------
    def invoke(self, payload: dict[str, Any] | None) -> dict[str, Any]:
        payload = payload or {}
        action = payload.get("action")
        if action is None and "claims" in payload:
            action = "run"
        action = (action or "health").lower()
        try:
            return self._dispatch(action, payload)
        except KeyError as exc:
            return {"ok": False, "error": f"missing field: {exc}"}

    def _dispatch(self, action: str, payload: dict[str, Any]) -> dict[str, Any]:
        svc = self._service
        if action == "health":
            return {"ok": True, "status": "ok", "edition": "agentcore",
                    "wiring": self._wiring}
        if action == "run":
            run_id = svc.start_run({"claims": payload.get("claims") or []})
            return {"ok": True, "run_id": run_id,
                    "tallies": self._tallies(run_id)}
        if action == "run_sample":
            sample = json.loads((DATA / "sample_mixed.json").read_text())
            run_id = svc.start_run(sample)
            return {"ok": True, "run_id": run_id,
                    "tallies": self._tallies(run_id)}
        if action == "claims":
            run_id = payload["run_id"]
            cases = svc.claims_for_run(run_id)
            if not cases:
                return {"ok": False, "error": f"unknown run {run_id}"}
            return {
                "ok": True,
                "run_id": run_id,
                "tallies": self._tallies(run_id),
                "claims": [to_view(c).model_dump(mode="json") for c in cases],
            }
        if action == "claim":
            case = svc.get_claim(payload["claim_id"])
            if case is None:
                return {"ok": False,
                        "error": f"unknown claim {payload['claim_id']}"}
            return {"ok": True,
                    "claim": to_view(case).model_dump(mode="json")}
        if action in ("approve", "reject"):
            return self._decide(payload["claim_id"], action.upper())
        if action == "audit":
            events = svc.audit_events(payload["run_id"])
            return {"ok": True, "run_id": payload["run_id"],
                    "count": len(events), "events": events}
        if action == "graph":
            return {"ok": True, "mermaid": svc.mermaid()}
        if action == "evals_smoke":
            from claimlens_evals import run_smoke

            return {"ok": True, "smoke": run_smoke()}
        return {"ok": False, "error": f"unknown action {action!r}"}

    # -- helpers ---------------------------------------------------------
    def _decide(self, claim_id: str, decision: str) -> dict[str, Any]:
        svc = self._service
        if svc.get_claim(claim_id) is None:
            return {"ok": False, "error": f"unknown claim {claim_id}"}
        result = svc.decide(claim_id, decision)
        if not result["ok"]:
            return {"ok": False, "claim_id": claim_id,
                    "error": result["reason"]}
        return {"ok": True, "claim_id": claim_id, "status": result["status"]}

    def _tallies(self, run_id: str) -> dict[str, int]:
        tallies = {"FAST_TRACK": 0, "ADJUSTER_REVIEW": 0, "ESCALATE": 0,
                   "flagged": 0, "partial": 0}
        for case in self._service.claims_for_run(run_id):
            if case.disposition is not None:
                tallies[case.disposition.value] += 1
            if case.flags:
                tallies["flagged"] += 1
            if case.partial:
                tallies["partial"] += 1
        return tallies


def build_handler(tools: str | None = None) -> AgentCoreHandler:
    service, wiring, _client = build_service(tools)
    return AgentCoreHandler(service, wiring)
