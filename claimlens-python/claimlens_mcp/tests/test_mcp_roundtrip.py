"""Real MCP round-trip: a server subprocess is spawned over stdio and
tools are listed and called through the actual protocol (T015)."""

import pytest

from claimlens_core import Passage, Policy
from claimlens_mcp import McpClaimHistory, McpPolicyStore, McpRagPort, default_client


@pytest.fixture(scope="module")
def client():
    with default_client() as c:
        yield c


def test_tools_listed(client):
    assert set(client.list_tools()) == {
        "policy_lookup",
        "claim_history",
        "coverage_guide_search",
    }


def test_policy_lookup_found(client):
    data = client.call("policy_lookup", {"policy_number": "POL-1001"})
    assert data["found"] is True
    assert data["deductible"] == 500.0
    assert data["status"] == "active"


def test_policy_lookup_unknown_never_invented(client):
    data = client.call("policy_lookup", {"policy_number": "POL-9999"})
    assert data["found"] is False


def test_claim_history(client):
    data = client.call("claim_history", {"policy_number": "POL-1001"})
    assert [h["claim_id"] for h in data["history"]] == ["CLM-HIST-001"]


def test_coverage_guide_search_returns_cited_passages(client):
    data = client.call(
        "coverage_guide_search", {"query": "injury claim specialist", "k": 3}
    )
    source_ids = [p["source_id"] for p in data["passages"]]
    assert "injury" in source_ids


def test_port_adapters_over_mcp(client):
    policy = McpPolicyStore(client).get_policy("POL-1004")
    assert isinstance(policy, Policy)
    assert policy.limit == 10000.0
    assert McpPolicyStore(client).get_policy("POL-9999") is None

    history = McpClaimHistory(client).history_for("POL-1004")
    assert [h.claim_id for h in history] == ["CLM-HIST-002"]

    passages = McpRagPort(client).retrieve("theft claim no police report", k=3)
    assert passages and all(isinstance(p, Passage) for p in passages)
    assert "fraud" in [p.source_id for p in passages]
