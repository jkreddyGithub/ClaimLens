"""Profile factories for the AgentCore edition.

Retrieval (build_rag):
  CLAIMLENS_KB_ID set   -> BedrockKnowledgeBaseRag, mode "bedrock-kb"
  CLAIMLENS_KB_ID unset -> local CoverageGuideRag from claimlens_rag,
                           mode "local-minilm" (or
                           "local-lexical-fallback" when the MiniLM
                           model cannot load). The fallback is the
                           documented offline default — the mode is
                           returned and surfaced, never hidden.

Explainer (build_agentcore_explainer):
  CLAIMLENS_PROVIDER=bedrock -> BedrockConverseExplainer (boto3)
  anything else              -> claimlens_agents.build_explainer
                                (stub default / openai / anthropic /
                                langchain bedrock), unchanged.
"""

from __future__ import annotations

import os
from typing import Any

from claimlens_core import RagPort

from .explainer import BedrockConverseExplainer
from .kb_rag import BedrockKnowledgeBaseRag


def build_rag() -> tuple[RagPort, str]:
    kb_id = os.environ.get("CLAIMLENS_KB_ID")
    if kb_id:
        return BedrockKnowledgeBaseRag(kb_id), "bedrock-kb"
    from claimlens_rag import CoverageGuideRag

    rag = CoverageGuideRag()
    return rag, f"local-{rag.embedding_mode}"


def build_agentcore_explainer(provider: str | None = None) -> Any:
    name = (provider or os.environ.get("CLAIMLENS_PROVIDER", "stub")).lower()
    if name == "bedrock":
        return BedrockConverseExplainer()
    from claimlens_agents import build_explainer

    return build_explainer(name)
