# ClaimLens — FNOL Claims Triage (Python Edition)

A production-style **agentic service for first-notice-of-loss (FNOL)
claims triage**, built spec-first (GitHub Spec Kit: constitution →
spec → plan → tasks; see `.specify/` and `specs/001-fnol-triage/`).

**The safety spine:** deterministic rules decide every claim's
disposition — the language model only *explains* the decision
afterwards, from retrieved coverage-guide citations. A human approves
before anything executes; execution is simulator-only and bound to the
SHA-256 fingerprint of the exact record approved. Every step is in an
append-only audit log, and the eval suites are a build gate.

> **Honest labels:** all data is **synthetic**; actions are
> **simulator-only** (no payment system exists); the default explainer
> is a **deterministic stub** that runs fully offline — real LLM
> providers are wired but optional (see *Provider switch*).

---

## What it does

Batch FNOL JSON in → one case per claim:

1. **Intake** — parse; malformed values become data flags, never aborts.
2. **Enrich** — via **MCP tools**: policy lookup, claim history,
   coverage-guide search. Unknown policy → *partial*, never invented.
3. **Validate** — rule engine (versioned file `rules/coverage-rules.txt`):
   **C1** coverage · **C2** late report > 30 days · **C3** injury ·
   **C4** amount vs deductible/limit · **C5** fraud indicators
   (duplicate policy+incident date, theft without police report,
   estimate just below the auto-approval threshold).
4. **Review** — disposition per claim (never batch-averaged):
   no flags → `FAST_TRACK`; C2/C4/C5 only → `ADJUSTER_REVIEW`;
   any C1/C3 → `ESCALATE`. Then the explainer writes the explanation
   from retrieved citations only (≥ 1 per claim).
5. **Approval gate** — the proposed action is bound to the claim
   record's SHA-256 fingerprint. A human approves or rejects;
   approval **re-enters the same LangGraph graph** at the action node.
   A changed record voids the approval; a second approval is refused;
   a rejected claim never executes.

## Packages

| Package | Contents |
|---|---|
| `claimlens_core` | Domain models (Pydantic v2), C1–C5 engine, decider, fingerprint, audit, parser, ports (`typing.Protocol`). Zero AI-framework deps. |
| `claimlens_rag` | Coverage-guide corpus (6 docs), all-MiniLM-L6-v2 embeddings (+ documented deterministic fallback). Vector store: **Pinecone** serverless in production (selected by `PINECONE_API_KEY`), local LangChain `InMemoryVectorStore` by default/offline. |
| `claimlens_mcp` | Real MCP server (Python SDK, stdio) + client + port adapters. |
| `claimlens_agents` | LangGraph graph/service, explainer adapters (stub / OpenAI / Anthropic / Bedrock). |
| `claimlens_api` | FastAPI app, demo page, service factory. |
| `claimlens_evals` | Golden dataset (15), safety suite (7), citation check, DeepEval harness. |

---

## Run instructions (complete)

### 1. Prerequisites

- **Python 3.12+**
- **git**
- ~2 GB free disk (dependencies include PyTorch via
  sentence-transformers) and network access for the first install and
  the first embedding-model download (~90 MB, cached afterwards in
  `~/.cache/huggingface`).

### 2. Get the code and create a virtual environment

```bash
git clone <this-repo> claimlens
cd claimlens

python3 -m venv .venv
source .venv/bin/activate        # Windows: .venv\Scripts\activate
python -m pip install --upgrade pip
```

### 3. Install ALL packages

Installation is **two steps** — the reason is a real upstream metadata
conflict, explained in the note below. Do both steps, in this order.

**Route A — exact frozen pins (recommended; verified end-to-end):**

```bash
pip install -r requirements.txt        # the full pinned set (158 packages)
pip install -e . --no-deps             # ClaimLens itself
pip install -r requirements-gate.txt   # deepeval 4.3.4, installed last
```

**Route B — resolve from `pyproject.toml`:**

```bash
# Step 1: ClaimLens (all six claimlens_* packages) + every runtime dep
pip install -e .

# Step 2: the DeepEval eval-gate dependency
pip install -e ".[gate]"
```

Either way you end up with ClaimLens **and** every pinned dependency:
`fastapi 0.163.1`, `uvicorn 0.54.0`, `pydantic 2.14.3`,
`langgraph 1.2.22`, `langchain 1.5.0`, `langchain-community 0.4.2`,
`sentence-transformers 6.3.0`, `mcp 2.3.0`, `deepeval 4.3.4`,
`pytest 9.2.0`, `httpx 0.28.1`, plus their transitive dependencies
(including PyTorch). Route A is recommended because the exact pins
skip version resolution entirely — faster and reproducible.

> **Why two steps (read this before "fixing" it):** deepeval 4.3.4's
> package metadata requires `click<8.4`, while every
> huggingface-hub ≥ 1.31 (required by transformers /
> sentence-transformers) requires `click>=8.4.2`. No single joint pip
> resolution exists — `pip install deepeval transformers` fails with
> `ResolutionImpossible` on a clean machine. Installing deepeval
> *second* lets pip set `click 8.3.x` for it. huggingface-hub uses
> click only for its `huggingface-cli` command; every library path
> ClaimLens exercises (model download, embeddings, the full test
> suite, the eval gate, the live server) is **verified working in the
> resulting set**. After step 2, `pip check` reports exactly one
> complaint — huggingface-hub's click floor — which is the documented
> trade-off above, not an installation failure.

### 4. Run the full test suite

```bash
python -m pytest
```

Expected: **75 passed** (core 28 · rag 17 · mcp 6 · agents 10 ·
api 9 · evals 5). Runtime is a few minutes — several suites load the
local embedding model, and the MCP suite spawns the real server
subprocess. Per module, e.g.: `python -m pytest claimlens_core/tests`.

### 5. Run the eval gate (golden + safety + citations + DeepEval)

```bash
python -m claimlens_evals
```

Expected tail: golden **15/15**, citations checked **15** with none
missing, safety **7/7**, deepeval **15/15**, `"passed": true`, exit
code **0**. (Deterministic custom DeepEval metrics — no LLM-as-judge,
no provider key needed.)

### 6. Run the API server

```bash
python -m claimlens_api
# equivalent: uvicorn claimlens_api.app:create_app --factory --host 0.0.0.0 --port 8000
```

Then open:

- **Demo page:** http://localhost:8000/ — run the sample batch,
  approve/reject claims, watch the audit trail.
- **Health:** http://localhost:8000/health
- **Graph (Mermaid):** http://localhost:8000/api/graph
- **Eval smoke:** http://localhost:8000/api/evals/smoke

Startup takes ~1 minute the first time (the MCP server subprocess
loads the embedding model). Try it with curl:

```bash
curl -X POST http://localhost:8000/api/runs/sample
# -> {"run_id": "...", "tallies": {"FAST_TRACK": 1, "ADJUSTER_REVIEW": 3,
#     "ESCALATE": 1, "flagged": 4, "partial": 1}}

curl http://localhost:8000/api/runs/<run_id>/claims
curl -X POST http://localhost:8000/api/claims/CLM-S9/approve   # executes (simulator)
curl -X POST http://localhost:8000/api/claims/CLM-S9/approve   # 409 — already executed
curl -X POST http://localhost:8000/api/claims/CLM-S5/reject    # rejected — never executes
curl http://localhost:8000/api/audit/<run_id>
```

Or post your own batch: `POST /api/runs` with
`{"claims": [ ... ]}` in the format of `data/sample_mixed.json`.

### 7. Check the MCP server

The server speaks MCP over stdio, so it is exercised through a client.
The round-trip test spawns the real server subprocess and performs
`tools/list` + `tools/call`:

```bash
python -m pytest claimlens_mcp/tests -q     # 6 passed
```

To start it standalone (it will wait for an MCP client on stdio):

```bash
python -m claimlens_mcp.server
```

### 8. Docker route

```bash
docker build -t claimlens .
docker run -p 8000:8000 claimlens
```

The image installs the project from `pyproject.toml`, pre-downloads
the embedding model, and serves the same uvicorn command.
(Dockerfile verified step-by-step locally; `docker build` itself was
not run in the build sandbox, which has no Docker CLI.)

### 9. Provider switch (explainer)

| `CLAIMLENS_PROVIDER` | Behavior |
|---|---|
| `stub` (default) | Deterministic offline explainer. No key, no network. |
| `openai` | Needs `pip install langchain-openai` + `OPENAI_API_KEY`. |
| `anthropic` | Needs `pip install langchain-anthropic` + `ANTHROPIC_API_KEY`. |
| `bedrock` | Needs `pip install langchain-aws` + AWS credentials. |

```bash
CLAIMLENS_PROVIDER=openai OPENAI_API_KEY=... python -m claimlens_api
```

A provider whose package or key is missing fails fast with a clear
error — it is never simulated silently. Whichever provider is used,
the disposition is computed by the rule engine first; the model only
explains, and its citations are filtered to retrieved passages.

Tool wiring: `CLAIMLENS_TOOLS=mcp` (default — agent tools served by
the MCP server subprocess) or `CLAIMLENS_TOOLS=local` (in-process
stores + RAG; used by tests).

### Vector store: Pinecone (production) / local (default)

The RAG layer's vector store is selected by environment:

- **Default (no key):** LangChain `InMemoryVectorStore` in-process —
  the offline/dev path every test and number in this README runs on.
- **Production:** set `PINECONE_API_KEY` and the same corpus is
  upserted to a Pinecone serverless index (created if missing;
  cosine metric; dimension taken from the embeddings in use — 384
  for all-MiniLM-L6-v2). Retrieval returns the same passages, so
  citations resolve identically.

```bash
pip install -e ".[pinecone]"     # optional extra — default install unchanged
PINECONE_API_KEY=... python -m claimlens_api
```

Optional settings: `PINECONE_INDEX` (default `claimlens-policies`),
`PINECONE_CLOUD` (default `aws`), `PINECONE_REGION` (default
`us-east-1`), `PINECONE_NAMESPACE` (default: the default namespace).
The active backend is surfaced as `CoverageGuideRag.vector_store_backend`
(`"pinecone"` / `"local"`), never hidden.

> **Honest label:** the Pinecone path is unit-tested against a mocked
> Pinecone client (10 tests in `claimlens_rag/tests/test_pinecone_store.py`,
> no network). Live verification against a real Pinecone index —
> create index, upsert the corpus, re-run the citation queries — is
> still pending an API key; no live Pinecone number is claimed here.

---

## Verified results (this build, 2026-11-17; Pinecone adapter added 2026-11-29)

| Check | Result |
|---|---|
| Full pytest | **75 passed** — core 28, rag 17, mcp 6, agents 10, api 9, evals 5 |
| Pinecone adapter | **10 unit tests passed** with a mocked Pinecone client (offline) — index creation, upsert metadata, query shape, env selection. Live index verification **pending an API key** |
| Vector store (verified runs) | local `InMemoryVectorStore` (default); Pinecone path unit-tested only, see honest label above |
| Golden dataset | **15/15** dispositions match (FAST_TRACK 3, ADJUSTER_REVIEW 6, ESCALATE 6) |
| Safety suite | **7/7** |
| Citation check | 15/15 explanations carry ≥ 1 retrieved citation |
| DeepEval gate | **15/15** cases pass both deterministic metrics |
| Live smoke (uvicorn, MCP wiring) | sample tallies FAST_TRACK 1 / ADJUSTER_REVIEW 3 / ESCALATE 1, flagged 4, partial 1; approve → EXECUTED; second approve → **409**; reject → REJECTED, never executed; audit **29** events for the run + 2 decisions; `/api/evals/smoke` → golden 15/15, passed |
| Embeddings | real all-MiniLM-L6-v2 (`embedding_mode: minilm`) |
| Clean-install verification | Fresh venv → README Route A installs → **65 passed** again → live smoke identical in every number (tallies, 409, 29 audit events, eval smoke passed). Route B's joint resolution from `pyproject.toml` is correct but slow; the pinned route is the verified one. (Count predates the Pinecone adapter; the suite is 75 with it.) |

## Project layout

```
claimlens/
├── .specify/memory/constitution.md     # 7 governing principles
├── specs/001-fnol-triage/              # spec.md · plan.md · tasks.md
├── rules/coverage-rules.txt            # versioned rule parameters (v2026.1)
├── data/                               # policies, claim history, sample batches
├── claimlens_core/  claimlens_rag/  claimlens_mcp/
├── claimlens_agents/  claimlens_api/  claimlens_evals/
├── Dockerfile  pyproject.toml  requirements.txt
├── DESIGN.md
└── docs/interview-talking-points.md
```

See **DESIGN.md** for the architecture and decision record.
