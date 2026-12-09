# Implementation Plan: FNOL Claims Triage Review — AWS Bedrock / AgentCore Edition

**Spec:** `spec.md` (unchanged — one spec, three stacks) ·
**Constitution:** `.specify/memory/constitution.md`

This plan adapts the Python edition's plan to the AWS Bedrock /
AgentCore stack. The domain, rule engine, graph, eval suites, golden
dataset, and safety spine are the verified Python edition's, reused
unchanged. What changes is the *deployment and provider layer*:
AgentCore Runtime packaging, Bedrock Knowledge Bases retrieval, and
a Bedrock Converse explainer — each behind the same core ports.

## Architecture

```
AgentCore Runtime (ARM64 container, :8080)
  POST /invocations ──▶ BedrockAgentCoreApp entrypoint (claimlens_agentcore/app.py)
                              │
                              ▼  handler dispatch (action: run/approve/…)
                        TriageService (LangGraph StateGraph — unchanged)
                              │
        ┌─────────────────────┼───────────────────────────┐
        ▼                     ▼                           ▼
  MCP server (stdio)    RagPort                    ExplainerPort
  policy_lookup         ├─ CLAIMLENS_KB_ID set:    ├─ stub (default, offline)
  claim_history         │    Bedrock Knowledge     ├─ bedrock: Converse API
  coverage_guide_search │    Base Retrieve API     │    (Nova / Claude)
                        └─ unset: local MiniLM     └─ openai / anthropic
  (production path:            RAG (offline default)      (via LangChain)
   AgentCore Gateway —
   see DESIGN.md)
```

## Modules (built and tested one at a time, in this order)

| # | Package | Contents | Status |
|---|---|---|---|
| 1 | `claimlens_core` | Domain, ports, parser, C1–C5 engine, decider, fingerprint, audit — reused verbatim from the Python edition | verified there; re-verified here |
| 2 | `claimlens_rag` | Local MiniLM RAG over the coverage-guide corpus — the offline retrieval default and the KB's ingestion content | reused |
| 3 | `claimlens_mcp` | Real MCP server (policy_lookup, claim_history, coverage_guide_search) + client adapters | reused |
| 4 | `claimlens_agents` | LangGraph graph, stub/LangChain explainers, approval re-entry | reused |
| 5 | `claimlens_bedrock` | **New.** `BedrockKnowledgeBaseRag` (Retrieve API → RagPort), `BedrockConverseExplainer` (Converse API → ExplainerPort), profile factories with honest fallback reporting | new, offline-tested with fake boto3 clients |
| 6 | `claimlens_agentcore` | **New.** AgentCore factory (tools/rag/explainer wiring), invocation handler (run/claims/approve/reject/audit/graph/evals_smoke/health), `BedrockAgentCoreApp` entrypoint, local server mode | new |
| 7 | `claimlens_api` | FastAPI surface from the Python edition (parity/demo; the AgentCore entrypoint is this edition's primary surface) | reused |
| 8 | `claimlens_evals` | Golden + safety + citation suites and the DeepEval gate — unchanged, exact-parity bar | reused |

## Invocation contract (AgentCore)

| Payload | Result |
|---|---|
| `{"action": "run", "claims": [...]}` | run_id + disposition tallies |
| `{"action": "run_sample"}` | bundled sample run + tallies |
| `{"action": "claims", "run_id": ...}` | per-claim views with citations |
| `{"action": "approve" / "reject", "claim_id": ...}` | new status, or `{"ok": false, "error": ...}` (the 409 equivalent) |
| `{"action": "audit", "run_id": ...}` | events + count |
| `{"action": "graph"}` / `{"action": "evals_smoke"}` / `{"action": "health"}` | Mermaid / gate smoke / wiring report |

## Design decisions

1. **Ports make the cloud swappable.** Bedrock adapters implement the
   same `RagPort` / `ExplainerPort` protocols as the local adapters;
   the graph and rules cannot tell which is wired. Env vars select.
2. **KB citations keep local meanings.** The bundled corpus is
   ingested into the Knowledge Base with metadata sidecars
   (`deploy/kb/*.metadata.json`) so a KB citation's source id is the
   same `injury` / `coverage` / … id a local run produces.
3. **Offline by default, honestly.** No AWS account is connected in
   the authoring environment: the default profile (stub explainer +
   local retriever + MCP tools) verifies everything locally, and the
   deploy runbook marks every account-side step as such. Nothing
   claims to have been deployed.
4. **Gateway is a documented path, not a fake.** Locally the MCP
   server runs over stdio exactly as in the other editions; DESIGN.md
   describes the AgentCore Gateway production topology (MCP target,
   IAM-scoped) without pretending it exists here.
5. **One spec, three stacks.** spec.md and the constitution are
   copied unchanged; only plan/tasks adapt. The eval gate is the
   parity contract: golden 15/15, safety 7/7, citations 15/15.

## Constitution Check

| Principle | How the plan satisfies it |
|---|---|
| 1. Rules decide | Unchanged core; Converse explainer's return type has no disposition field, citations filtered to retrieved set |
| 2. Human gate | Fingerprint-bound approval in the unchanged graph; approve/reject are explicit invocations |
| 3. Bounded autonomy | MCP tools read-only; the only mutating action is the gated simulator; IAM execution role is least-privilege in the runbook |
| 4. Evals gate | Identical suites + DeepEval harness; build fails on red |
| 5. Audit | Append-only audit written at every node transition; queryable via the audit action |
| 6. Honest labels | Stub default, synthetic data, simulator-only; deploy steps written but NOT executed — stated in README |
| 7. Spec before code; modular | This package precedes the new code; modules green one at a time; core keeps zero AI-framework deps |

**Result: PASS — no exceptions.**
