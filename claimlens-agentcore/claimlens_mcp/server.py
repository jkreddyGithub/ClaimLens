"""ClaimLens MCP server (Python SDK, stdio transport).

Exposes the read-only enrichment tools the agent consumes:
  - policy_lookup        — policy store join
  - claim_history        — prior claims for a policy
  - coverage_guide_search — RAG over the coverage-guide corpus

The agent holds no direct store references; MCP is the tool boundary
(Plan decision 3). Tools never mutate anything.

Run:  python -m claimlens_mcp.server
Data dir: $CLAIMLENS_DATA_DIR or <repo>/data.
"""

from __future__ import annotations

import os
from pathlib import Path

from mcp.server.mcpserver import MCPServer

from claimlens_core import InMemoryClaimHistory, InMemoryPolicyStore
from claimlens_rag import CoverageGuideRag

DATA_DIR = Path(
    os.environ.get(
        "CLAIMLENS_DATA_DIR",
        Path(__file__).resolve().parents[1] / "data",
    )
)


def build_server() -> MCPServer:
    policies = InMemoryPolicyStore.from_file(DATA_DIR / "policies.json")
    history = InMemoryClaimHistory.from_file(DATA_DIR / "claim_history.json")
    rag = CoverageGuideRag()

    server = MCPServer(
        "claimlens-tools",
        instructions=(
            "Read-only ClaimLens enrichment tools for FNOL claims triage. "
            "policy_lookup returns found=false for unknown policies — never "
            "invent policy data."
        ),
    )

    @server.tool()
    def policy_lookup(policy_number: str) -> dict:
        """Look up a policy by number. Returns {"found": false, ...} when
        the policy is not in the store."""
        policy = policies.get_policy(policy_number)
        if policy is None:
            return {"found": False, "policy_number": policy_number}
        return {"found": True, **policy.model_dump(mode="json")}

    @server.tool()
    def claim_history(policy_number: str) -> dict:
        """Return prior claims recorded for a policy (may be empty)."""
        entries = history.history_for(policy_number)
        return {
            "policy_number": policy_number,
            "history": [e.model_dump(mode="json") for e in entries],
        }

    @server.tool()
    def coverage_guide_search(query: str, k: int = 3) -> dict:
        """Search the coverage guide; returns cited passages with
        source ids. Explanations may only cite these passages."""
        passages = rag.retrieve(query, k=k)
        return {"passages": [p.model_dump(mode="json") for p in passages]}

    return server


def main() -> None:
    build_server().run(transport="stdio")


if __name__ == "__main__":
    main()
