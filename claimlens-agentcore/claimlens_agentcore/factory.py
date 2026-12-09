"""Service wiring for the AgentCore edition.

Enrichment tools (policy / history):
  CLAIMLENS_TOOLS=mcp (default): real MCP server subprocess over
    stdio is the tool boundary (same as the other editions).
  CLAIMLENS_TOOLS=local: in-process stores (tests, offline demos).

Retrieval (RAG port), via claimlens_bedrock.build_rag:
  CLAIMLENS_KB_ID set   -> Bedrock Knowledge Base (deployed profile)
  CLAIMLENS_KB_ID unset -> local MiniLM retriever over the bundled
                           corpus (offline default; mode reported)

Explainer, via claimlens_bedrock.build_agentcore_explainer:
  CLAIMLENS_PROVIDER=stub (default, offline) / bedrock (Converse) /
  openai / anthropic. The provider never touches the decision path.
"""

from __future__ import annotations

import os
from pathlib import Path
from typing import Any

from claimlens_agents import TriageDeps, TriageService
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


def build_service(
    tools: str | None = None,
) -> tuple[TriageService, dict[str, Any], object | None]:
    """Returns (service, wiring_info, mcp_client_or_None). The caller
    owns the MCP client's lifecycle when one is created."""
    mode = (tools or os.environ.get("CLAIMLENS_TOOLS", "mcp")).lower()
    client = None
    rag_override = None
    if mode == "mcp":
        from claimlens_mcp import McpClaimHistory, McpPolicyStore, McpRagPort

        client = _start_mcp_client()
        policy_store = McpPolicyStore(client)
        history = McpClaimHistory(client)
        rag_override = McpRagPort(client)
    elif mode == "local":
        policy_store = InMemoryPolicyStore.from_file(DATA / "policies.json")
        history = InMemoryClaimHistory.from_file(DATA / "claim_history.json")
    else:
        raise RuntimeError(f"unknown CLAIMLENS_TOOLS mode: {mode!r}")

    from claimlens_bedrock import build_agentcore_explainer, build_rag

    if os.environ.get("CLAIMLENS_KB_ID"):
        rag, rag_mode = build_rag()  # Bedrock Knowledge Base wins over MCP RAG
    elif rag_override is not None:
        rag, rag_mode = rag_override, "mcp-coverage-guide-search"
    else:
        rag, rag_mode = build_rag()

    explainer = build_agentcore_explainer()
    deps = TriageDeps(
        case_store=InMemoryCaseStore(),
        audit=InMemoryAuditLog(),
        engine=RuleEngine(load_rules(ROOT / "rules" / "coverage-rules.txt")),
        policy_store=policy_store,
        history=history,
        rag=rag,
        explainer=explainer,
        executor=SimulatorExecutor(),
    )
    info = {
        "tools": mode,
        "rag": rag_mode,
        "provider": os.environ.get("CLAIMLENS_PROVIDER", "stub").lower(),
        "kb_id": os.environ.get("CLAIMLENS_KB_ID"),
        "bedrock_model_id": os.environ.get("CLAIMLENS_BEDROCK_MODEL_ID"),
    }
    return TriageService(deps), info, client


def _start_mcp_client() -> Any:
    from claimlens_mcp import default_client

    return default_client().start()
