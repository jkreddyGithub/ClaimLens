FROM python:3.12-slim

WORKDIR /app
ENV PYTHONUNBUFFERED=1 \
    PIP_NO_CACHE_DIR=1

# Project metadata first (README is referenced by pyproject).
COPY pyproject.toml README.md ./
COPY claimlens_core ./claimlens_core
COPY claimlens_rag ./claimlens_rag
COPY claimlens_mcp ./claimlens_mcp
COPY claimlens_agents ./claimlens_agents
COPY claimlens_api ./claimlens_api
COPY claimlens_evals ./claimlens_evals
COPY data ./data
COPY rules ./rules

# Installs ClaimLens and ALL pinned dependencies (pyproject.toml),
# then the DeepEval gate dependency as a second step — deepeval's
# click<8.4 metadata conflicts with huggingface-hub's click>=8.4.2,
# so no single joint resolution exists (see README, step 3).
RUN pip install .
RUN pip install ".[gate]"

# Pre-download the embedding model so the container is self-contained.
RUN python -c "from huggingface_hub import snapshot_download; snapshot_download('sentence-transformers/all-MiniLM-L6-v2')"

EXPOSE 8000
# Default wiring: agent tools served by the MCP server subprocess
# (CLAIMLENS_TOOLS=mcp). Set CLAIMLENS_TOOLS=local for in-process tools.
CMD ["uvicorn", "claimlens_api.app:create_app", "--factory", "--host", "0.0.0.0", "--port", "8000"]
