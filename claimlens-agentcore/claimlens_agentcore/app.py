"""AgentCore Runtime entrypoint.

    python -m claimlens_agentcore.app     # local server on :8080
    agentcore launch                      # deploys this file's app

Amazon Bedrock AgentCore Runtime invokes the agent by POSTing a JSON
payload to /invocations; the bedrock-agentcore SDK routes it to the
@entrypoint function below and returns its dict as the response body.
GET /ping is served by the SDK for runtime health checks.

The service is built lazily on first invocation: importing this
module must stay cheap and side-effect free (no MCP subprocess, no
model load) because the runtime imports it before accepting traffic.
The handler is a process-wide singleton — the in-memory case store
is the system of record for the life of the runtime session, the
same contract as the other editions' servers.
"""

from __future__ import annotations

from typing import Any

from bedrock_agentcore.runtime import BedrockAgentCoreApp

from .handler import AgentCoreHandler, build_handler

app = BedrockAgentCoreApp()
_handler: AgentCoreHandler | None = None


def get_handler() -> AgentCoreHandler:
    global _handler
    if _handler is None:
        _handler = build_handler()
    return _handler


@app.entrypoint
def invoke(payload: dict[str, Any] | None, context: Any = None) -> dict[str, Any]:
    """AgentCore invocation entrypoint. See handler.py for the
    payload contract (run / run_sample / claims / approve / reject /
    audit / graph / evals_smoke / health)."""
    return get_handler().invoke(payload)


if __name__ == "__main__":
    app.run()
