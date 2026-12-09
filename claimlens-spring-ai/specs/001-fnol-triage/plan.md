# Implementation Plan: FNOL Claims Triage Review — Spring AI Edition

**Spec:** `spec.md` · **Constitution:** `.specify/memory/constitution.md`
**Sibling edition:** Python (`../claimlens-python/`) — same spec, same
rule file, same golden dataset, same safety suite.

## Architecture

Production-style Java agentic service. A LangGraph4j StateGraph runs six
nodes; enrichment tools are exposed as Spring AI `@Tool` beans (with the
Spring AI MCP client wired for external MCP servers); a Spring Boot app
exposes the workflow over REST with OpenAPI; a JUnit eval module is the
production gate.

```
FNOL batch (JSON)
      │
      ▼
┌─────────────┐   ┌──────────────┐   ┌───────────────┐   ┌──────────────┐
│  1. Intake  │──▶│  2. Enrich   │──▶│  3. Validate  │──▶│  4. Review   │
│  one case   │   │  policy +    │   │  C1–C5 rule   │   │  disposition │
│  per claim  │   │  history via │   │  engine       │   │  + RAG expl. │
└─────────────┘   │  tool ports  │   └───────────────┘   └──────┬───────┘
                  └──────────────┘                              │
                                                                ▼
┌─────────────┐   ┌──────────────┐                      ┌──────────────┐
│  6. Action  │◀──│  Simulator   │◀──── approval ──────│ 5. Approval  │
│  payment /  │   │  executes    │      re-enters       │  Gate        │
│  reserve    │   │  once        │      the graph       │  fingerprint │
└─────────────┘   └──────────────┘                      └──────────────┘
```

## Modules (built and tested one at a time, in this order)

| # | Module | Contents | Depends on |
|---|---|---|---|
| 1 | `claimlens-core` | Domain records, ports (interfaces), FNOL batch parser (Jackson), C1–C5 engine driven by the versioned rule file, disposition decider, SHA-256 fingerprinting, in-memory adapters, append-only audit, deterministic explainer; synthetic data pack (policies, history, samples, golden) on the classpath | — |
| 2 | `claimlens-rag-langchain4j` | LangChain4j RAG over the synthetic coverage-guide corpus (same 6 documents as the Python edition); all-MiniLM-L6-v2 embeddings, in-memory embedding store; retrieval returns passages with source ids | core |
| 3 | `claimlens-ai-springai` | Explainer via Spring AI ChatClient: advisors (logging, guardrail), structured output, provider switch stub (default) / Ollama / Bedrock Converse; `@Tool` beans for policy lookup, claim history, coverage-guide search; Spring AI MCP client wiring (disabled by default, as in AccessLens 3.0) | core |
| 4 | `claimlens-agents-langgraph` | LangGraph4j StateGraph (intake → enrich → validate → review → approval gate; approval re-enters at action via a START conditional edge); triage service with fingerprint-bound approve/reject | core, ai, rag (tests) |
| 5 | `claimlens-aws-agentcore` | AgentCore runtime adapter over AWS SDK v2 (InvokeAgentRuntime); inert until `CLAIMLENS_AGENTCORE_ARN` is set | core |
| 6 | `claimlens-app` | Spring Boot app: endpoints below, OpenAPI (springdoc), demo page, Dockerfile | all above |
| 7 | `claimlens-evals` | Golden dataset suite (15 claims), 7-case safety suite, citation check, Spring-AI-path eval (incl. hostile model) as JUnit tests — the build fails on red | core, ai, rag, agents |

## API contracts

| Endpoint | Purpose |
|---|---|
| `POST /api/runs` | Start a run from an uploaded FNOL batch (201) |
| `POST /api/runs/sample` | Start a run from the bundled sample batch (201) |
| `GET /api/runs/{run_id}/claims` | Per-claim flags, disposition, explanation, citations |
| `GET /api/claims/{claim_id}` | One claim view |
| `POST /api/claims/{claim_id}/approve` | Approve the proposed action (fingerprint-checked; 409 on refusal) |
| `POST /api/claims/{claim_id}/reject` | Reject — the claim never executes |
| `GET /api/audit/{run_id}` | Append-only audit trail |
| `GET /api/graph` and `GET /api/graph/mermaid` | The workflow graph (Mermaid) |
| `GET /api/evals/smoke` | Smoke eval result (golden + citations on an isolated service) |
| `GET /health` | Liveness + active wiring (tools mode, provider) |
| `GET /` | Demo page |

## Design decisions

1. **Per-claim disposition, never a batch verdict** — mirrors the LDNG
   per-loan rule; a batch average hides escalations.
2. **Rules as versioned data** — `rules/coverage-rules.txt` (v2026.1,
   shared with the Python edition) drives the engine, so a coverage-guide
   update is a data change, not a code change.
3. **Tools behind a boundary** — enrichment data is exposed through
   Spring AI `@Tool` beans and the MCP client wiring, following the
   AccessLens 3.0 pattern; the graph nodes consume core ports, so the
   same tools can serve any MCP client.
4. **Citations are retrieved, not remembered** — explanation citations
   are filtered to the passages the RAG layer returned for that claim.
5. **Store is the system of record** — graph state carries ids and small
   values; claim records persist via the case-store port (the LangGraph
   serialization lesson from AccessLens 3.0 / LDNG).
6. **Offline by default** — stub ChatModel + local MiniLM embeddings;
   provider config (Ollama / Bedrock Converse) switches the explainer
   only, never the decision path.
7. **Behavioral parity with the Python edition** — parser messages, flag
   details, audit stages, approval-gate semantics, and smoke tallies are
   mirrored so the two editions can be compared number for number.

## Constitution Check

| Principle | How the plan satisfies it |
|---|---|
| 1. Rules decide | Disposition computed in `claimlens-core` before any model call; `Explanation` record has no disposition field |
| 2. Human gate | Fingerprint-bound approval; executor re-checks fingerprint at execution |
| 3. Bounded autonomy | Tool beans read-only; the only mutating action is the gated simulator |
| 4. Evals gate | Golden + safety + citation suites in `claimlens-evals`; `mvn test` fails on red |
| 5. Audit | Append-only audit written at every node transition |
| 6. Honest labels | Stub default, synthetic data, simulator-only — stated in README |
| 7. Spec before code; modular | This package precedes code; modules green one at a time |

**Result: PASS — no exceptions.**
