"""Service wiring for the API.

CLAIMLENS_TOOLS=mcp (default): the agent's enrichment ports are the
MCP adapters — a real MCP server subprocess over stdio is the tool
boundary (Plan decision 3).
CLAIMLENS_TOOLS=local: in-process stores + local RAG (tests, offline
demos). Both wirings run the identical graph and rules.
"""

from __future__ import annotations

import os
from pathlib import Path

from claimlens_agents import TriageDeps, TriageService, build_explainer
from claimlens_core import (
    InMemoryAuditLog,
    InMemoryCaseStore,
    InMemoryClaimHistory,
    InMemoryPolicyStore,
    RuleEngine,
    SimulatorExecutor,
    load_rules,
)

ROOT = Path(__file__).resolve().parents[1]
DATA = ROOT / "data"


def build_service(tools: str | None = None) -> tuple[TriageService, object | None]:
    """Returns (service, mcp_client_or_None). The caller owns the MCP
    client's lifecycle when one is created."""
    mode = (tools or os.environ.get("CLAIMLENS_TOOLS", "mcp")).lower()
    client = None
    if mode == "mcp":
        from claimlens_mcp import (
            McpClaimHistory,
            McpPolicyStore,
            McpRagPort,
            default_client,
        )

        client = default_client().start()
        policy_store = McpPolicyStore(client)
        history = McpClaimHistory(client)
        rag = McpRagPort(client)
    elif mode == "local":
        from claimlens_rag import CoverageGuideRag

        policy_store = InMemoryPolicyStore.from_file(DATA / "policies.json")
        history = InMemoryClaimHistory.from_file(DATA / "claim_history.json")
        rag = CoverageGuideRag()
    else:
        raise RuntimeError(f"unknown CLAIMLENS_TOOLS mode: {mode!r}")

    deps = TriageDeps(
        case_store=InMemoryCaseStore(),
        audit=InMemoryAuditLog(),
        engine=RuleEngine(load_rules(ROOT / "rules" / "coverage-rules.txt")),
        policy_store=policy_store,
        history=history,
        rag=rag,
        explainer=build_explainer(),
        executor=SimulatorExecutor(),
    )
    return TriageService(deps), client
