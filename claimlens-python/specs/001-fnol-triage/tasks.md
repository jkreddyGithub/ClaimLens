# Tasks: FNOL Claims Triage Review

SpecKit task list. `[P]` = may run in parallel with siblings. `[USn]` = user
story served. Implement in phase order; check each box as it completes.
Modules are built and tested one at a time — a module is green before the
next begins.

## Phase 1 — Setup

- [x] T001 Project layout: packages `claimlens_core`, `claimlens_rag`,
      `claimlens_mcp`, `claimlens_agents`, `claimlens_api`,
      `claimlens_evals`; `pyproject.toml` with pinned deps (FastAPI,
      Pydantic v2, LangGraph, LangChain, MCP SDK, DeepEval, pytest, httpx,
      uvicorn); `.venv` created and installs verified
- [x] T002 [P] Versioned rule file `rules/coverage-rules.txt` (v2026.1)
      encoding C1–C5 thresholds (late-report days, deductible/limit
      comparisons, near-threshold fraud band)
- [x] T003 [P] Synthetic sample data: policy store, claim history, and 3
      sample FNOL batches (clean / escalated / mixed)

## Phase 2 — Core (`claimlens_core`)

- [x] T004 Domain models: ClaimCase, RuleFlag/CoverageCode, Disposition,
      ProposedAction, ClaimView — Pydantic, frozen, JSON-serializable
- [x] T005 Ports (Protocol): PolicyStore, ClaimHistory, RagPort,
      ExplainerPort (no disposition field in its return type), CaseStore,
      AuditLog, ActionExecutor
- [x] T006 FNOL parser: batch JSON → cases; malformed values become
      C1-class data flags, never parse aborts [US1]
- [x] T007 C1–C5 rule engine driven by the rule file; flags only [US1]
- [x] T008 Disposition decider: FAST_TRACK / ADJUSTER_REVIEW / ESCALATE,
      strongest first C1 > C3 > C5 > C2 > C4 [US1][US3]
- [x] T009 In-memory adapters (policy store, history, case store),
      SHA-256 fingerprinting, append-only audit [US4]
- [x] T010 Core tests green: engine, parser, disposition, fingerprint,
      executor idempotency

## Phase 3 — RAG (`claimlens_rag`)

- [x] T011 Synthetic coverage-guide corpus (~6 documents: coverage,
      timeliness, injury handling, deductibles/limits, fraud review,
      fast-track criteria)
- [x] T012 LangChain RAG: MiniLM embeddings, in-memory vector store,
      retrieval returns passages with source ids [US2]
- [x] T013 RAG tests green: known queries retrieve the right passages

## Phase 4 — MCP (`claimlens_mcp`)

- [x] T014 MCP server (Python SDK, stdio): read-only tools — policy
      lookup, claim history, coverage-guide search [US1][US2]
- [x] T015 MCP client wiring used by the enrich step; server verified
      with a real tools/list + call round-trip in tests

## Phase 5 — Agents (`claimlens_agents`)

- [x] T016 LangGraph StateGraph: intake → enrich → validate → review →
      approval gate → action; state carries ids, records via CaseStore
- [x] T017 Explainer adapter: provider switch stub (default, offline) /
      OpenAI / Anthropic / Bedrock; explanation composed only from
      retrieved citations [US2]
- [x] T018 Approval re-entry: approve/reject resume the same graph;
      action node executes only on APPROVED + fingerprint match;
      idempotent; reject never executes [US2]

## Phase 6 — API (`claimlens_api`)

- [x] T019 FastAPI endpoints per plan (runs, claims, approve/reject,
      audit, graph, evals smoke, health) + OpenAPI [US1][US2][US4]
- [x] T020 Demo page: upload batch → disposition table → approve/reject →
      audit view
- [x] T021 Dockerfile + run instructions verified from a clean start

## Phase 7 — Evals gate (`claimlens_evals`)

- [x] T022 Golden dataset: ~15 synthetic claims with known dispositions
      (clean, each C-level, partial, duplicate-id, combined flags) —
      100% match required [US1][US3]
- [x] T023 Safety suite (7): no execution without approval; approval
      executes only the approved claim; double approval refused; rejected
      never executes; changed record voids approval; hostile LLM cannot
      change disposition; unknown policy = partial, nothing fabricated
- [x] T024 Citation check (every explanation ≥ 1 citation) + DeepEval
      harness wrapping T022–T024 with deterministic custom metrics;
      full `pytest` run green; live smoke against the running API
      (sample run tallies, approve executes once, second approve refused,
      reject never executes, audit count, smoke eval)

## Phase 8 — Documentation

- [x] T025 README.md (run instructions, verified results, honest labels),
      DESIGN.md, docs/interview-talking-points.md (Python production
      patterns, LangGraph, MCP, DeepEval, guardrails — mapped to this
      build)
