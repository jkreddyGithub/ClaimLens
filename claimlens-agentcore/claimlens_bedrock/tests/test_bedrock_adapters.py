"""Offline tests for the Bedrock adapters. Fake boto3 clients only —
no AWS calls, no credentials. These verify the adapter contracts
(port shapes, response mapping, citation filtering); the AWS-side
behavior is exercised only in a real deployment (see README)."""

from __future__ import annotations

import pytest

from claimlens_bedrock import (
    BedrockConverseExplainer,
    BedrockKnowledgeBaseRag,
    build_agentcore_explainer,
    build_rag,
)
from claimlens_core import FnolRecord, Passage, RuleFlag, CoverageCode, FlagKind


class FakeAgentRuntimeClient:
    """Stands in for boto3 'bedrock-agent-runtime'."""

    def __init__(self, results):
        self._results = results
        self.calls = []

    def retrieve(self, **kwargs):
        self.calls.append(kwargs)
        return {"retrievalResults": self._results}


class FakeBedrockRuntimeClient:
    """Stands in for boto3 'bedrock-runtime'."""

    def __init__(self, text):
        self._text = text
        self.calls = []

    def converse(self, **kwargs):
        self.calls.append(kwargs)
        return {"output": {"message": {"content": [{"text": self._text}]}}}


def _record() -> FnolRecord:
    return FnolRecord(
        claim_id="CLM-T1",
        policy_number="POL-1001",
        incident_date="2026-09-10",
        reported_date="2026-09-11",
        claim_type="auto",
        description="test",
        estimated_amount=4000.0,
        injury_reported=True,
        third_party_involved=False,
        police_report_id=None,
    )


def _passages() -> list[Passage]:
    return [
        Passage(source_id="injury", title="Injury handling", text="..."),
        Passage(source_id="coverage", title="Coverage basics", text="..."),
    ]


# -- Knowledge Base RAG ----------------------------------------------------


def test_kb_retrieve_maps_results_to_passages():
    client = FakeAgentRuntimeClient(
        [
            {
                "content": {"text": "Injury claims escalate to a specialist."},
                "location": {
                    "type": "S3",
                    "s3Location": {"uri": "s3://kb-bucket/coverage-guide/injury.md"},
                },
                "score": 0.87,
            },
            {
                "content": {"text": "A policy must be active at incident."},
                "location": {
                    "type": "S3",
                    "s3Location": {"uri": "s3://kb-bucket/coverage-guide/coverage.md"},
                },
                "metadata": {"source_id": "coverage", "title": "Coverage basics"},
                "score": 0.71,
            },
        ]
    )
    rag = BedrockKnowledgeBaseRag("KB-TEST", client=client)
    passages = rag.retrieve("injury claim specialist handling", k=2)

    assert [p.source_id for p in passages] == ["injury", "coverage"]
    assert passages[0].title == "injury"  # derived from the S3 key stem
    assert passages[1].title == "Coverage basics"  # explicit metadata wins
    assert passages[0].score == pytest.approx(0.87)
    call = client.calls[0]
    assert call["knowledgeBaseId"] == "KB-TEST"
    assert call["retrievalQuery"]["text"] == "injury claim specialist handling"
    assert (
        call["retrievalConfiguration"]["vectorSearchConfiguration"]["numberOfResults"]
        == 2
    )


def test_kb_rag_requires_kb_id(monkeypatch):
    monkeypatch.delenv("CLAIMLENS_KB_ID", raising=False)
    with pytest.raises(RuntimeError, match="CLAIMLENS_KB_ID"):
        BedrockKnowledgeBaseRag(client=FakeAgentRuntimeClient([]))


def test_kb_rag_reads_kb_id_from_env(monkeypatch):
    monkeypatch.setenv("CLAIMLENS_KB_ID", "KB-FROM-ENV")
    rag = BedrockKnowledgeBaseRag(client=FakeAgentRuntimeClient([]))
    assert rag.kb_id == "KB-FROM-ENV"


# -- Converse explainer ------------------------------------------------------


def test_converse_explainer_filters_citations_to_retrieved():
    client = FakeBedrockRuntimeClient(
        "This claim involves an injury, so it escalates.\n"
        "CITATIONS: injury, not-a-real-source"
    )
    explainer = BedrockConverseExplainer("model-x", client=client)
    flags = [
        RuleFlag(code=CoverageCode.C3, kind=FlagKind.INJURY,
                 detail="injury reported")
    ]
    out = explainer.explain(record=_record(), flags=flags, passages=_passages())

    assert out.citations == ("injury",)  # unretrieved id filtered out
    assert not hasattr(out, "disposition")  # the type cannot carry a decision
    call = client.calls[0]
    assert call["modelId"] == "model-x"
    prompt = call["messages"][0]["content"][0]["text"]
    assert "do not" in prompt and "change it" in prompt  # guardrail wording


def test_converse_explainer_falls_back_to_top_passage():
    client = FakeBedrockRuntimeClient("Plain explanation, no citation line.")
    explainer = BedrockConverseExplainer(client=client)
    out = explainer.explain(record=_record(), flags=[], passages=_passages())
    assert out.citations == ("injury",)  # first retrieved passage


def test_converse_explainer_default_model(monkeypatch):
    monkeypatch.delenv("CLAIMLENS_BEDROCK_MODEL_ID", raising=False)
    explainer = BedrockConverseExplainer(client=FakeBedrockRuntimeClient("x"))
    assert explainer.model_id == "us.amazon.nova-lite-v1:0"


# -- Factories -----------------------------------------------------------------


def test_build_rag_falls_back_to_local_without_kb(monkeypatch):
    monkeypatch.delenv("CLAIMLENS_KB_ID", raising=False)
    rag, mode = build_rag()
    assert mode.startswith("local-")
    hits = rag.retrieve("injury claim specialist handling", k=1)
    assert hits and hits[0].source_id  # local retriever actually answers


@pytest.fixture
def fake_aws_env(monkeypatch):
    """Env credentials so botocore's credential chain resolves locally
    (in production, credentials come from the AgentCore execution
    role; IMDS lookup is disabled here to keep tests offline)."""
    monkeypatch.setenv("AWS_ACCESS_KEY_ID", "test-access-key")
    monkeypatch.setenv("AWS_SECRET_ACCESS_KEY", "test-secret-key")
    monkeypatch.setenv("AWS_EC2_METADATA_DISABLED", "true")
    monkeypatch.setenv("AWS_REGION", "us-east-1")


def test_build_rag_uses_kb_when_configured(monkeypatch, fake_aws_env):
    monkeypatch.setenv("CLAIMLENS_KB_ID", "KB-TEST")
    rag, mode = build_rag()
    assert mode == "bedrock-kb"
    assert isinstance(rag, BedrockKnowledgeBaseRag)


def test_build_agentcore_explainer_bedrock(monkeypatch, fake_aws_env):
    monkeypatch.setenv("CLAIMLENS_PROVIDER", "bedrock")
    explainer = build_agentcore_explainer()
    assert isinstance(explainer, BedrockConverseExplainer)


def test_build_agentcore_explainer_stub_default(monkeypatch):
    monkeypatch.delenv("CLAIMLENS_PROVIDER", raising=False)
    from claimlens_agents import StubExplainer

    assert isinstance(build_agentcore_explainer(), StubExplainer)
