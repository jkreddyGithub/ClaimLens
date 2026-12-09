# ClaimLens — AgentCore edition container image.
#
# Amazon Bedrock AgentCore Runtime requires an ARM64 Linux container
# that serves HTTP on port 8080 (/invocations + /ping — both handled
# by the bedrock-agentcore SDK). Build for the runtime platform:
#
#   docker build --platform linux/arm64 -t claimlens-agentcore .
#
# Written and reviewed, but NOT built in the authoring sandbox (no
# Docker CLI there) — see README "Docker route". The steps mirror the
# verified local install exactly.
FROM --platform=linux/arm64 python:3.12-slim

ENV PYTHONUNBUFFERED=1 \
    PYTHONPATH=/app \
    PIP_NO_CACHE_DIR=1

WORKDIR /app

# Dependencies first for layer caching. requirements.txt carries the
# pinned runtime set; the DeepEval gate deps are dev-only and are
# deliberately not in the runtime image.
COPY requirements.txt ./
RUN pip install --no-cache-dir -r requirements.txt

# Application source (data/, rules/ and the corpus are read relative
# to the source tree, so the tree itself is the runtime layout).
COPY claimlens_core ./claimlens_core
COPY claimlens_rag ./claimlens_rag
COPY claimlens_mcp ./claimlens_mcp
COPY claimlens_agents ./claimlens_agents
COPY claimlens_bedrock ./claimlens_bedrock
COPY claimlens_agentcore ./claimlens_agentcore
COPY claimlens_evals ./claimlens_evals
COPY claimlens_api ./claimlens_api
COPY data ./data
COPY rules ./rules
COPY pyproject.toml ./

EXPOSE 8080

# AgentCore Runtime entrypoint (BedrockAgentCoreApp server, :8080).
CMD ["python", "-m", "claimlens_agentcore"]
