"""ClaimLens FastAPI app (T019, T020).

    POST /api/runs                 start a run from a batch JSON body
    POST /api/runs/sample          start a run from the bundled sample
    GET  /api/runs/{id}/claims     claim views for a run
    GET  /api/claims/{id}          one claim view
    POST /api/claims/{id}/approve  human approval (fingerprint-bound)
    POST /api/claims/{id}/reject   human rejection (never executes)
    GET  /api/audit/{run_id}       append-only audit events
    GET  /api/graph                Mermaid diagram of the agent graph
    GET  /api/evals/smoke          eval-gate smoke result (cached)
    GET  /health                   liveness
    GET  /                         demo page
"""

from __future__ import annotations

import json
import os
from pathlib import Path
from typing import Any

from fastapi import FastAPI, HTTPException, Request
from fastapi.responses import HTMLResponse, PlainTextResponse
from pydantic import BaseModel

from claimlens_agents import TriageService
from claimlens_core import to_view

from .factory import DATA, build_service

STATIC = Path(__file__).resolve().parent / "static"


class RunIn(BaseModel):
    claims: list[dict[str, Any]]


def create_app(service: TriageService | None = None) -> FastAPI:
    app = FastAPI(title="ClaimLens", version="0.1.0")
    mcp_client = None
    if service is None:
        service, mcp_client = build_service()
    app.state.service = service
    app.state.mcp_client = mcp_client
    app.state.smoke_cache: dict[str, Any] | None = None

    @app.on_event("shutdown")
    def _shutdown() -> None:
        if mcp_client is not None:
            mcp_client.close()

    @app.get("/health")
    def health() -> dict[str, Any]:
        return {
            "status": "ok",
            "tools": os.environ.get("CLAIMLENS_TOOLS", "mcp"),
            "provider": os.environ.get("CLAIMLENS_PROVIDER", "stub"),
        }

    @app.post("/api/runs", status_code=201)
    def start_run(body: RunIn) -> dict[str, Any]:
        run_id = service.start_run(body.model_dump())
        return {"run_id": run_id}

    @app.post("/api/runs/sample", status_code=201)
    def start_sample_run() -> dict[str, Any]:
        payload = json.loads((DATA / "sample_mixed.json").read_text())
        run_id = service.start_run(payload)
        return {"run_id": run_id, "tallies": _tallies(service, run_id)}

    @app.get("/api/runs/{run_id}/claims")
    def run_claims(run_id: str) -> dict[str, Any]:
        cases = service.claims_for_run(run_id)
        if not cases:
            raise HTTPException(404, f"unknown run {run_id}")
        return {
            "run_id": run_id,
            "tallies": _tallies(service, run_id),
            "claims": [to_view(c).model_dump(mode="json") for c in cases],
        }

    @app.get("/api/claims/{claim_id}")
    def one_claim(claim_id: str) -> dict[str, Any]:
        case = service.get_claim(claim_id)
        if case is None:
            raise HTTPException(404, f"unknown claim {claim_id}")
        return to_view(case).model_dump(mode="json")

    @app.post("/api/claims/{claim_id}/approve")
    def approve(claim_id: str) -> dict[str, Any]:
        return _decide(service, claim_id, "APPROVE")

    @app.post("/api/claims/{claim_id}/reject")
    def reject(claim_id: str) -> dict[str, Any]:
        return _decide(service, claim_id, "REJECT")

    @app.get("/api/audit/{run_id}")
    def audit(run_id: str) -> dict[str, Any]:
        return {"run_id": run_id, "events": service.audit_events(run_id)}

    @app.get("/api/graph", response_class=PlainTextResponse)
    def graph() -> str:
        return service.mermaid()

    @app.get("/api/evals/smoke")
    def evals_smoke() -> dict[str, Any]:
        if app.state.smoke_cache is None:
            from claimlens_evals import run_smoke

            app.state.smoke_cache = run_smoke()
        return app.state.smoke_cache

    @app.get("/", response_class=HTMLResponse)
    def demo() -> str:
        return (STATIC / "demo.html").read_text(encoding="utf-8")

    return app


def _tallies(service: TriageService, run_id: str) -> dict[str, int]:
    tallies = {"FAST_TRACK": 0, "ADJUSTER_REVIEW": 0, "ESCALATE": 0,
               "flagged": 0, "partial": 0}
    for case in service.claims_for_run(run_id):
        if case.disposition is not None:
            tallies[case.disposition.value] += 1
        if case.flags:
            tallies["flagged"] += 1
        if case.partial:
            tallies["partial"] += 1
    return tallies


def _decide(service: TriageService, claim_id: str, decision: str) -> dict[str, Any]:
    if service.get_claim(claim_id) is None:
        raise HTTPException(404, f"unknown claim {claim_id}")
    result = service.decide(claim_id, decision)
    if not result["ok"]:
        raise HTTPException(409, result["reason"])
    return {"claim_id": claim_id, "status": result["status"]}


# ASGI entry: uvicorn claimlens_api.app:create_app --factory
# (No module-level app instance: building the default service starts
# the MCP server subprocess, which must not happen on import.)
