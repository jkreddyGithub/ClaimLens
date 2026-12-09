# Tasks: FNOL Claims Triage Review — AWS Bedrock / AgentCore Edition

SpecKit task list for the third stack of the same spec. Tasks T001–
T024 mirror the Python edition (the reused packages satisfy them and
were re-verified in this tree); T025–T034 are the AgentCore-edition
tasks. Check each box as it completes. Modules green one at a time.

## Phase 1 — Setup

- [x] T001 Project layout: the six Python-edition packages copied
      unchanged, plus `claimlens_bedrock` and `claimlens_agentcore`;
      `pyproject.toml` adds boto3 + bedrock-agentcore pins; `.venv`
      created and installs verified
- [x] T002 [P] Versioned rule file `rules/coverage-rules.txt` (v2026.1) — reused
- [x] T003 [P] Synthetic sample data: policy store, claim history, 3 sample batches — reused

## Phase 2 — Core (`claimlens_core`) — reused, re-verified

- [x] T004 Domain models (Pydantic, frozen, JSON-serializable)
- [x] T005 Ports (Protocol): PolicyStore, ClaimHistory, RagPort,
      ExplainerPort (no disposition field), CaseStore, AuditLog,
      ActionExecutor
- [x] T006 FNOL parser: malformed values become C1-class data flags [US1]
- [x] T007 C1–C5 rule engine driven by the rule file; flags only [US1]
- [x] T008 Disposition decider, strongest first C1 > C3 > C5 > C2 > C4 [US1][US3]
- [x] T009 In-memory adapters, SHA-256 fingerprinting, append-only audit [US4]
- [x] T010 Core tests green in this tree (28)

## Phase 3 — RAG (`claimlens_rag`) — reused, re-verified

- [x] T011 Coverage-guide corpus (6 documents)
- [x] T012 LangChain RAG: MiniLM embeddings, in-memory store, cited passages [US2]
- [x] T013 RAG tests green in this tree (7)

## Phase 4 — MCP (`claimlens_mcp`) — reused, re-verified

- [x] T014 MCP server (stdio): policy lookup, claim history, coverage-guide search [US1][US2]
- [x] T015 MCP client round-trip tests green in this tree (6)

## Phase 5 — Agents (`claimlens_agents`) — reused, re-verified

- [x] T016 LangGraph StateGraph: intake → enrich → validate → review → approval gate → action
- [x] T017 Explainer adapters: stub (default) / OpenAI / Anthropic / Bedrock via LangChain [US2]
- [x] T018 Approval re-entry; idempotent action; reject never executes [US2]
- [x] T019 Agent tests green in this tree (10)

## Phase 6 — Bedrock adapters (`claimlens_bedrock`) — NEW

- [x] T025 `BedrockKnowledgeBaseRag`: Bedrock Knowledge Base Retrieve
      API behind RagPort; KB id from `CLAIMLENS_KB_ID`; source ids
      derived from ingestion metadata / S3 key stem so citations match
      the local profile's meanings
- [x] T026 `BedrockConverseExplainer`: Converse API behind
      ExplainerPort; model id from `CLAIMLENS_BEDROCK_MODEL_ID`
      (default Amazon Nova Lite profile); same prompt and citation
      filtering as the LangChain explainer
- [x] T027 Profile factories: KB set → bedrock-kb mode; unset →
      local MiniLM fallback, mode reported honestly; provider=bedrock
      → Converse explainer, else the agents factory (stub default)
- [x] T028 Bedrock adapter tests green, fully offline (fake boto3
      clients): response mapping, citation filtering, env config,
      factory fallback (10)

## Phase 7 — AgentCore packaging (`claimlens_agentcore`) — NEW

- [x] T029 AgentCore factory: tools (mcp default / local), retrieval
      (KB > MCP search > local), explainer wiring; wiring report
- [x] T030 Invocation handler: run / run_sample / claims / claim /
      approve / reject / audit / graph / evals_smoke / health;
      refusals return `{ok: false, error}` (409 equivalent)
- [x] T031 `BedrockAgentCoreApp` entrypoint (`@app.entrypoint`),
      lazy service build (import has no side effects); local server
      mode `python -m claimlens_agentcore` on :8080
- [x] T032 Handler tests green (9): tallies, citations, approve-once,
      double-approve refused, reject never executes, audit count 29,
      entrypoint import is side-effect free

## Phase 8 — API parity (`claimlens_api`) — reused, re-verified

- [x] T020 FastAPI endpoints + demo page (parity surface)
- [x] T021 API tests green in this tree (9)

## Phase 9 — Evals gate (`claimlens_evals`) — reused, re-verified

- [x] T022 Golden dataset 15/15 (FAST_TRACK 3 / ADJUSTER_REVIEW 6 / ESCALATE 6)
- [x] T023 Safety suite 7/7, incl. hostile-LLM and direct-executor cases
- [x] T024 Citation check 15/15 + DeepEval gate 15/15; eval tests
      green in this tree (5); `python -m claimlens_evals` exits 0

## Phase 10 — Deploy packaging (written, NOT executed — no AWS account)

- [x] T033 Dockerfile (ARM64, :8080, runtime deps only) +
      `.bedrock_agentcore.yaml` (placeholders marked) +
      `deploy/kb/` ingestion bundle (corpus + metadata sidecars);
      `docker build` NOT run (no Docker CLI) — stated in README
- [x] T034 Live local smoke through the AgentCore entrypoint server
      (default MCP wiring): sample tallies FT 1 / AR 3 / ESC 1,
      approve executes once, second approve refused, reject never
      executes, audit count 29, evals_smoke passed

## Phase 11 — Documentation

- [x] T035 README.md (complete run instructions for all packages,
      env-var matrix, Docker route, full AWS deploy runbook with
      account-side steps marked, verified results, honest labels),
      DESIGN.md (AgentCore architecture: Runtime, Knowledge Bases,
      Gateway path, IAM boundaries), docs/interview-talking-points.md
      (Bedrock / AgentCore / Knowledge Bases / deployment angles)
