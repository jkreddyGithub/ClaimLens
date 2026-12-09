"""ClaimLens Bedrock adapters: Knowledge Bases retrieval and the
Converse explainer, behind the same core ports as every other
adapter. Used by the AgentCore edition's wiring; the offline default
profile never constructs them."""

from .explainer import BedrockConverseExplainer
from .factory import build_agentcore_explainer, build_rag
from .kb_rag import BedrockKnowledgeBaseRag

__all__ = [
    "BedrockConverseExplainer",
    "BedrockKnowledgeBaseRag",
    "build_agentcore_explainer",
    "build_rag",
]
