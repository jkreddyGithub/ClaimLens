"""ClaimLens AgentCore edition: the triage service packaged for
Amazon Bedrock AgentCore Runtime. app.py is the runtime entrypoint;
handler.py holds the invocation dispatch (identical logic locally
and deployed); factory.py wires tools / retrieval / explainer."""

from .handler import AgentCoreHandler, build_handler

__all__ = ["AgentCoreHandler", "build_handler"]
