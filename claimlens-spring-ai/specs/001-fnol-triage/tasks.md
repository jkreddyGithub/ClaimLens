# Tasks: FNOL Claims Triage Review — Spring AI Edition

SpecKit task list. `[P]` = may run in parallel with siblings. `[USn]` = user
story served. Implement in phase order; check each box as it completes.
Modules are built and tested one at a time — a module is green before the
next begins.

## Phase 1 — Setup

- [x] T001 Project layout: Maven multi-module build (`claimlens-core`,
      `claimlens-ai-springai`, `claimlens-rag-langchain4j`,
      `claimlens-agents-langgraph`, `claimlens-aws-agentcore`,
      `claimlens-app`, `claimlens-evals`); versions pinned to the
      AccessLens 3.0 baseline (Spring Boot 3.5.16, Spring AI 1.1.8,
      LangChain4j 1.23.0, LangGraph4j 1.9.9, AWS SDK 2.59.1)
- [x] T002 [P] Versioned rule file `rules/coverage-rules.txt` (v2026.1,
      shared with the Python edition) encoding C1–C5 thresholds
- [x] T003 [P] Synthetic data pack on the core classpath: policy store,
      claim history, 3 sample FNOL batches (clean / escalated / mixed),
      golden dataset (15 claims + expected dispositions)

## Phase 2 — Core (`claimlens-core`)

- [x] T004 Domain models: ClaimCase, RuleFlag/CoverageCode, Disposition,
      ProposedAction, ClaimView — immutable records, JSON-serializable
- [x] T005 Ports (interfaces): PolicyStore, ClaimHistory, RagPort,
      ExplainerPort (return type has no disposition field), CaseStore,
      AuditLog, ActionExecutor, AgentRuntime
- [x] T006 FNOL parser: batch JSON → cases; malformed values become
      C1-class data flags, never parse aborts [US1]
- [x] T007 C1–C5 rule engine driven by the rule file; flags only [US1]
- [x] T008 Disposition decider: FAST_TRACK / ADJUSTER_REVIEW / ESCALATE,
      strongest first C1 > C3 > C5 > C2 > C4 [US1][US3]
- [x] T009 In-memory adapters (policy store, history, case store),
      SHA-256 fingerprinting, append-only audit [US4]
- [x] T010 Core tests green: engine, parser, disposition, fingerprint,
      executor idempotency

## Phase 3 — RAG (`claimlens-rag-langchain4j`)

- [x] T011 Synthetic coverage-guide corpus (6 documents shared with the
      Python edition: coverage, timeliness, injury, amounts, fraud,
      fast-track)
- [x] T012 LangChain4j RAG: all-MiniLM-L6-v2 embeddings, in-memory
      embedding store, retrieval returns passages with source ids [US2]
- [x] T013 RAG tests green: known queries retrieve the right passages

## Phase 4 — Spring AI adapter (`claimlens-ai-springai`)

- [x] T014 Explainer over ChatClient: labeled-line prompt, structured
      output, citations filtered to retrieved passages; deterministic
      fallback explainer on any provider failure [US2]
- [x] T015 Provider switch: stub ChatModel (default, offline) / Ollama /
      Bedrock Converse, selected by configuration; guardrail advisor
      blocks decision-override text
- [x] T016 MCP wiring: `@Tool` beans (policy lookup, claim history,
      coverage-guide search) + Spring AI MCP client (disabled by
      default), following the AccessLens 3.0 pattern
- [x] T017 Adapter tests green: stub explainer composes from flags +
      passages; hostile model output cannot carry a disposition

## Phase 5 — Agents (`claimlens-agents-langgraph`)

- [x] T018 LangGraph4j StateGraph: intake → enrich → validate → review →
      approval gate; approval re-enters at action via START conditional
      edge; state carries ids, records via CaseStore
- [x] T019 Triage service: start run, fingerprint-bound approve/reject
      (changed record voids approval; double approval refused; reject
      never executes) [US2]
- [x] T020 Agent tests green: full run over the sample batches; approval
      executes once; audit trail complete per claim

## Phase 6 — AgentCore adapter (`claimlens-aws-agentcore`)

- [x] T021 AgentRuntime adapter over AWS SDK v2 InvokeAgentRuntime;
      inert and honestly unavailable until `CLAIMLENS_AGENTCORE_ARN`
      is set; client built lazily

## Phase 7 — App (`claimlens-app`)

- [x] T022 REST endpoints per plan (runs, claims, approve/reject, audit,
      graph/mermaid, evals smoke, health) + OpenAPI via springdoc
      [US1][US2][US4]
- [x] T023 Demo page: sample run → disposition table → approve/reject →
      audit view
- [x] T024 Dockerfile + run instructions verified from a clean start

## Phase 8 — Evals gate (`claimlens-evals`)

- [x] T025 Golden dataset: 15 synthetic claims with known dispositions
      (FAST_TRACK 3 / ADJUSTER_REVIEW 6 / ESCALATE 6) — 100% match
      required [US1][US3]
- [x] T026 Safety suite (7): no execution without approval; approval
      executes only the approved claim; double approval refused;
      rejected never executes (even via direct executor call); changed
      record voids approval; hostile LLM cannot change disposition;
      unknown policy = partial, nothing fabricated
- [x] T027 Citation check (every explanation ≥ 1 citation) + Spring AI
      path eval; full `mvn test` green; live smoke against the booted
      app (sample tallies, approve executes once, second approve 409,
      reject never executes, audit count, smoke eval, graph/mermaid)

## Phase 9 — Documentation

- [x] T028 README.md (complete run instructions, verified results,
      honest labels), DESIGN.md, docs/interview-talking-points.md
      (Spring AI, LangGraph4j, MCP, evals, guardrails — mapped to this
      build)
