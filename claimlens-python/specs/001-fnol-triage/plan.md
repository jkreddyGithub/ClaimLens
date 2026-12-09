# Implementation Plan: FNOL Claims Triage Review

**Spec:** `spec.md` · **Constitution:** `.specify/memory/constitution.md`

## Architecture

Production-style Python agentic service. A LangGraph (Python) StateGraph
runs six nodes; tools are consumed through a real MCP server; a FastAPI
app exposes the workflow; DeepEval + pytest form the eval gate.

```
FNOL batch (JSON)
      │
      ▼
┌─────────────┐   ┌──────────────┐   ┌───────────────┐   ┌──────────────┐
│  1. Intake  │──▶│  2. Enrich   │──▶│  3. Validate  │──▶│  4. Review   │
│  one case   │   │  policy +    │   │  C1–C5 rule   │   │  disposition │
│  per claim  │   │  history via │   │  engine       │   │  + RAG expl. │
└─────────────┘   │  MCP tools   │   └───────────────┘   └──────┬───────┘
                  └──────────────┘                              │
                                                                ▼
┌─────────────┐   ┌──────────────┐                      ┌──────────────┐
│  6. Action  │◀──│  Simulator   │◀──── approval ──────│ 5. Approval  │
│  payment /  │   │  executes    │      re-enters       │  Gate        │
│  reserve    │   │  once        │      the graph       │  fingerprint │
└─────────────┘   └──────────────┘                      └──────────────┘
```

## Modules (built and tested one at a time, in this order)

| # | Package | Contents | Depends on |
|---|---|---|---|
| 1 | `claimlens_core` | Domain models (Pydantic, frozen), ports (Protocol), FNOL batch parser, C1–C5 engine driven by the versioned rule file, disposition decider, fingerprinting, in-memory adapters, append-only audit | — |
| 2 | `claimlens_rag` | LangChain RAG over a synthetic coverage-guide corpus; local MiniLM embeddings, in-memory vector store; returns cited passages | core ports |
| 3 | `claimlens_mcp` | MCP server (Python SDK) exposing read-only tools: policy lookup, claim history, coverage-guide search; MCP client used by the enrich node | core, rag |
| 4 | `claimlens_agents` | LangGraph StateGraph (intake → enrich → validate → review → approval gate → action); explanation via a provider-switched chat model (stub default); approval re-enters the graph; state persisted via the case store (store is the system of record) | core, rag, mcp |
| 5 | `claimlens_api` | FastAPI app: endpoints below, OpenAPI docs, demo page, Dockerfile | agents |
| 6 | `claimlens_evals` | Golden dataset suite, safety suite, citation check (pytest), wrapped in a DeepEval harness with deterministic custom metrics; LLM-judge metrics only when a provider key is configured | all |

## API contracts

| Endpoint | Purpose |
|---|---|
| `POST /api/runs` | Start a run from an uploaded FNOL batch |
| `POST /api/runs/sample` | Start a run from the bundled sample batch |
| `GET /api/runs/{run_id}/claims` | Per-claim flags, disposition, explanation, citations |
| `POST /api/claims/{claim_id}/approve` | Approve the proposed action (fingerprint-checked) |
| `POST /api/claims/{claim_id}/reject` | Reject — the claim never executes |
| `GET /api/audit/{run_id}` | Append-only audit trail |
| `GET /api/graph` | The workflow graph (Mermaid) |
| `GET /api/evals/smoke` | Smoke eval result |
| `GET /health` | Liveness |

## Design decisions

1. **Per-claim disposition, never a batch verdict** — mirrors the LDNG
   per-loan rule; a batch average hides escalations.
2. **Rules as versioned data** — `rules/coverage-rules.txt` (v2026.1)
   drives the engine, so a coverage-guide update is a data change, not a
   code change.
3. **MCP is the tool boundary** — enrichment tools live behind a real MCP
   server, so the same tools can serve any MCP client; the agent holds no
   direct store references.
4. **Citations are retrieved, not remembered** — explanation text may only
   cite passages the RAG layer returned for that claim.
5. **Store is the system of record** — graph state carries ids and small
   values; claim records persist via the case-store port (the LangGraph
   serialization lesson from AccessLens 3.0 / LDNG).
6. **Offline by default** — stub chat model + local embeddings; provider
   keys (OpenAI / Anthropic / Bedrock) switch the explainer only, never
   the decision path.

## Constitution Check

| Principle | How the plan satisfies it |
|---|---|
| 1. Rules decide | Disposition computed in `claimlens_core` before any model call; explanation type has no disposition field |
| 2. Human gate | Fingerprint-bound approval; action node re-checks fingerprint at execution |
| 3. Bounded autonomy | MCP tools read-only; the only mutating action is the gated simulator |
| 4. Evals gate | Golden + safety + citation suites in `claimlens_evals`; build fails on red |
| 5. Audit | Append-only audit written at every node transition |
| 6. Honest labels | Stub default, synthetic data, simulator-only — stated in README |
| 7. Spec before code; modular | This package precedes code; modules green one at a time |

**Result: PASS — no exceptions.**
