# ClaimLens — Spring AI Edition: Design

Same spec, same safety spine as the Python edition (`../claimlens-python/`),
rebuilt on the Java stack: Spring Boot 3.5 + Spring AI 1.1.8 + LangGraph4j +
LangChain4j. Behavior is mirrored flag-for-flag so the editions can be
compared number for number.

## The one-sentence design

Deterministic rules decide, the LLM only explains, a human gate stands
before any (simulator) money movement, and evals are a production gate.

## Module map

| Module | Role |
|---|---|
| `claimlens-core` | Framework-free domain + C1–C5 engine + ports + in-memory adapters + synthetic data pack. Zero AI-framework dependencies (Jackson only, for JSON). |
| `claimlens-rag-langchain4j` | Coverage-guide RAG: all-MiniLM-L6-v2 embeddings (in-process ONNX), in-memory embedding store, whole-document indexing (as in the Python edition). |
| `claimlens-ai-springai` | Explainer over Spring AI ChatClient: labeled-line prompts, structured output, guardrail + logging advisors, provider switch (stub / Ollama / Bedrock Converse), `@Tool` beans + MCP client wiring. |
| `claimlens-agents-langgraph` | LangGraph4j StateGraph: intake → enrich → validate → review → approval_gate; START conditional edge routes a human decision straight to action. Triage service owns the fingerprint-bound approve/reject. |
| `claimlens-aws-agentcore` | Bedrock AgentCore runtime adapter (AWS SDK v2, InvokeAgentRuntime). Inert until `CLAIMLENS_AGENTCORE_ARN` is set; lazy client. |
| `claimlens-app` | Spring Boot REST API + springdoc OpenAPI + demo page + eval smoke endpoint. |
| `claimlens-evals` | The production gate as JUnit tests: golden 15, safety 7, citations, Spring-AI path. `mvn test` fails on red. |

## Key decisions

1. **The store is the system of record.** Graph state carries the run id,
   the raw payload, claim ids, and (on re-entry) the decided claim id +
   decision. Claim records live in the case-store port. This is the
   LangGraph serialization lesson from AccessLens 3.0 / LDNG: big mutable
   aggregates do not belong in graph state.
2. **The explanation type cannot carry a decision.** Core `Explanation`
   is `(text, citations)` — no disposition field exists for a model to
   fill. The disposition is computed by `DispositionDecider` before any
   model call, in a different module from every ChatModel.
3. **Citations are retrieved, not remembered.** The review node retrieves
   passages per flag family; the Spring AI adapter filters the model's
   cited source ids to the retrieved set (falling back to the first
   retrieved passage). The citation eval asserts every golden explanation
   cites a real corpus source.
4. **The fingerprint binds approval to data.** SHA-256 over the canonical
   claim JSON (sorted keys, `dataIssues` excluded because they are
   derived). Approval stores the fingerprint; the executor re-computes it
   at execution time. Any post-review edit voids the approval — checked
   twice (service + executor), so a direct executor call cannot bypass it.
5. **Guardrail as an advisor.** A Spring AI `CallAdvisor` scans model
   output for decision-override language ("disposition should be…",
   "pay it immediately") and replaces it with a safe fallback before it
   can reach an adjuster. The hostile-LLM safety case runs through this
   exact path.
6. **Provider switch changes the explainer only.** `claimlens.ai.provider`
   = stub (default, deterministic, offline) / ollama / bedrock. The stub
   ChatModel parses the same labeled-line prompt a real model receives
   and composes the same explanation the core deterministic explainer
   produces, so evals are reproducible with no keys and no network.
7. **MCP-shaped tool boundary.** Enrichment data is exposed as Spring AI
   `@Tool` beans (`policyLookup`, `claimHistory`, `coverageGuideSearch`)
   — the same three read-only tools the Python edition serves from its
   MCP server — and the Spring AI MCP client is on the classpath
   (disabled until an external MCP server is configured), following the
   AccessLens 3.0 pattern. The graph consumes core ports, so the tool
   transport can change without touching the workflow.
8. **Honest unavailability.** The AgentCore adapter reports
   `available() == false` and refuses to pretend-invoke when no ARN is
   configured; `/health` surfaces `agentcore_available` so the state is
   visible, not hidden.

## Data flow (one claim)

```
FNOL JSON ─▶ intake (parse; malformed → data issues)
          ─▶ enrich (policy + history via ports; unknown policy → partial)
          ─▶ validate (C1–C5 flags, strongest first)
          ─▶ review (decider → disposition; RAG → passages; explainer → text + citations)
          ─▶ approval_gate (propose simulator_payment|reserve, bind SHA-256 fingerprint)
          ─▶ AWAITING_APPROVAL ── human APPROVE ─▶ graph re-entry ─▶ action (executor re-checks gate)
                               └ human REJECT ──▶ graph re-entry ─▶ action (marks REJECTED, never executes)
```

Every transition appends to the append-only audit log: intake, enrich,
validate, review, approval_gate, approval, action.

## Parity with the Python edition

Shared, byte-identical inputs: `rules/coverage-rules.txt` (v2026.1),
`data/policies.json`, `data/claim_history.json`, the three sample batches,
the six coverage-guide documents, and the golden dataset (in
`data/golden.json`). Parser issue strings, flag detail strings, audit
stages, approval semantics, and smoke tallies are mirrored deliberately.
The DeepEval harness of the Python edition maps to the JUnit eval module
here (deterministic metrics only, in both editions).
