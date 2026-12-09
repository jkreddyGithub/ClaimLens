"""Bedrock Converse explainer adapter.

Implements the core ExplainerPort over a Bedrock foundation model via
the boto3 `bedrock-runtime` Converse API. Same contract as every other
explainer in ClaimLens: the disposition is computed by the
deterministic engine BEFORE this runs; the return type (Explanation)
has no disposition field, so the model can never decide (Principle
1); citations in the output are filtered to the passages actually
retrieved for the claim (citations are retrieved, not remembered).

Config: CLAIMLENS_BEDROCK_MODEL_ID (default: Amazon Nova Lite
inference profile), region from AWS_REGION / AWS_DEFAULT_REGION
(default us-east-1). The boto3 client is injectable for offline
tests; no AWS call happens at construction.
"""

from __future__ import annotations

import os
from typing import Any

from claimlens_core import Explanation, FnolRecord, Passage, RuleFlag

DEFAULT_MODEL_ID = "us.amazon.nova-lite-v1:0"


def build_prompt(
    *,
    record: FnolRecord,
    flags: list[RuleFlag],
    passages: list[Passage],
) -> str:
    """The explanation prompt — identical wording to the LangChain
    explainer in claimlens_agents, so providers are interchangeable."""
    flag_text = (
        "; ".join(f"{f.code} {f.kind.value}: {f.detail}" for f in flags)
        or "no flags"
    )
    passage_text = "\n\n".join(
        f"[{p.source_id}] {p.title}\n{p.text}" for p in passages
    )
    return (
        "Explain, in plain language for an adjuster, why this insurance "
        "claim was routed the way it was. The routing decision has "
        "already been made by a deterministic rule engine — do not "
        "change it or recommend a different one. Use only the passages "
        "below and cite them by source id, e.g. [injury].\n\n"
        f"Claim: {record.claim_id}, type {record.claim_type}, "
        f"policy {record.policy_number}.\n"
        f"Rule flags: {flag_text}\n\n"
        f"Coverage guide passages:\n{passage_text}\n\n"
        "End your explanation with a line 'CITATIONS: ' followed by "
        "the comma-separated source ids you used."
    )


def parse_explanation(text: str, passages: list[Passage]) -> Explanation:
    """Build an Explanation from raw model text, restricting citations
    to the retrieved set (falling back to the top retrieved passage)."""
    allowed = [p.source_id for p in passages]
    cited: list[str] = []
    for line in text.splitlines():
        if line.startswith("CITATIONS:"):
            cited = [
                token.strip().strip("[]")
                for token in line.split(":", 1)[1].split(",")
                if token.strip()
            ]
    citations = tuple(s for s in cited if s in allowed) or tuple(allowed[:1])
    return Explanation(text=text.strip(), citations=citations)


class BedrockConverseExplainer:
    """ExplainerPort over Bedrock Converse. Client injectable."""

    def __init__(
        self,
        model_id: str | None = None,
        *,
        region: str | None = None,
        client: Any = None,
        max_tokens: int = 600,
    ) -> None:
        self.model_id = (
            model_id
            or os.environ.get("CLAIMLENS_BEDROCK_MODEL_ID")
            or DEFAULT_MODEL_ID
        )
        self.region = (
            region
            or os.environ.get("AWS_REGION")
            or os.environ.get("AWS_DEFAULT_REGION")
            or "us-east-1"
        )
        self._max_tokens = max_tokens
        if client is None:
            import boto3

            client = boto3.client("bedrock-runtime", region_name=self.region)
        self._client = client

    def explain(
        self,
        *,
        record: FnolRecord,
        flags: list[RuleFlag],
        passages: list[Passage],
    ) -> Explanation:
        prompt = build_prompt(record=record, flags=flags, passages=passages)
        response = self._client.converse(
            modelId=self.model_id,
            messages=[{"role": "user", "content": [{"text": prompt}]}],
            inferenceConfig={"maxTokens": self._max_tokens, "temperature": 0},
        )
        text = response["output"]["message"]["content"][0]["text"]
        return parse_explanation(text, passages)
