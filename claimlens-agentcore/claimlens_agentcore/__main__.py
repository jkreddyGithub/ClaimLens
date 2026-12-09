"""Local run: python -m claimlens_agentcore
Starts the AgentCore app server on port 8080 (POST /invocations,
GET /ping) — the same server AgentCore Runtime runs in the cloud,
on your machine, in the offline default profile unless env vars
select Bedrock adapters (see README)."""

from .app import app

if __name__ == "__main__":
    app.run()
