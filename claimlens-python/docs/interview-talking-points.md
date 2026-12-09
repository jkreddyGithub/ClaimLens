# ClaimLens — Interview Talking Points

How to answer common questions from this build. Every claim below is
backed by code and a test in this repo.

## "Tell me about your production Python experience"

ClaimLens is a Python agentic service built package-first:
`claimlens_core` (framework-free domain + rule engine, Pydantic v2,
ports as `typing.Protocol`), then RAG, MCP, LangGraph agents, FastAPI,
and an evals package — each module's pytest suite green before the
next was built (65 tests total). Typed throughout, frozen value
objects at boundaries, one mutable aggregate (`ClaimCase`) owned by
the case store. The discipline mirrors my Java work: hexagonal
architecture, deterministic core, adapters at the edges.

## "How do you structure a FastAPI service?"

Thin HTTP layer over an application service: request/response models
with Pydantic, status codes that mean something (201 on run creation,
409 when an approval conflicts — e.g. double approval or a voided
fingerprint, 404 for unknown claims/runs), a factory-built app
(`create_app(service=...)`) so tests inject a local-wired service
through `TestClient` while production wires MCP tools. No module-level
app instance — building the default service starts the MCP subprocess,
and import time is the wrong place for that.

## "How do you use LangGraph?"

A `StateGraph` with six nodes — intake, enrich, validate, review,
approval gate, action. Two patterns worth naming: (1) **human-in-the-
loop by re-entry** — the graph ends at the approval gate; a human
decision re-invokes the same compiled graph and a conditional edge at
START routes straight to `action`, so intake never re-runs; (2)
**state stays small** — the graph state carries ids and the decision
only; the case store is the system of record, which keeps checkpoints
and retries honest.

## "What is MCP and have you actually built with it?"

Model Context Protocol — a standard tool boundary between an agent
and external capabilities. ClaimLens has a real MCP server (Python
SDK, stdio transport) exposing `policy_lookup`, `claim_history`, and
`coverage_guide_search`. The agent holds no store references; its
ports are adapters over MCP tool calls, verified by tests that spawn
the server subprocess and do real `tools/list` + `tools/call`
round-trips. The sync-graph/async-client impedance is handled with a
dedicated event-loop thread behind a blocking client facade.

## "How do you evaluate LLM systems? DeepEval?"

Evals are a **build gate**, not a dashboard. Three suites:
(1) a golden dataset of 15 synthetic claims with known dispositions —
100% match required; (2) a 7-case safety suite (no execution without
approval, double approval refused, rejected never executes, changed
record voids approval, hostile LLM cannot change a disposition,
unknown policy is partial with nothing fabricated, approval executes
only the approved claim); (3) a citation check — every explanation
must cite at least one retrieved passage. The golden suite also runs
through **DeepEval** with deterministic custom metrics
(`BaseMetric` subclasses: disposition accuracy, citation presence) —
deliberately no LLM-as-judge, because the gated properties are exact
checks and a judge would need a provider key and add variance.

## "What guardrails do you put around agents?"

Structural, not prompt-based: the explainer's return type has **no
disposition field**, so a model *cannot* carry a decision; citations
are filtered to passages actually retrieved; tools are read-only;
the only mutating action sits behind a human approval bound to the
SHA-256 fingerprint of the exact record reviewed, and the executor
re-verifies approval + fingerprint + idempotency before acting.
Prompt instructions are the weakest layer — these hold even against
a hostile model, which the safety suite demonstrates.

## "How does your RAG work?"

A six-document coverage-guide corpus in a LangChain
`InMemoryVectorStore`, whole-document chunks (the corpus is small and
each doc is one rule topic), all-MiniLM-L6-v2 embeddings. Retrieval
queries are derived from the claim's flag codes, and the explainer
may only cite what was retrieved. If the embedding model can't load,
a deterministic lexical embedding fallback engages and the mode is
surfaced — silent degradation is worse than an honest label.

## "How do you keep an LLM from hallucinating data?"

The model never sees a data-lookup path: enrichment joins come from
MCP tools over the actual stores; an unknown policy returns
`found=false` and the claim is marked *partial* with a C1 flag — the
pipeline routes it to a human instead of letting anything fill the
gap. The explanation layer receives only flags + retrieved passages.

## "What would you productionize next?"

Persistent case store (Postgres) behind the same port; LangGraph
checkpointer for durable resume; streamable-HTTP MCP transport with
auth; provider-backed explainer with DeepEval adding a judged
faithfulness metric *alongside* the deterministic ones; OpenTelemetry
traces keyed by run id joining the audit log.
