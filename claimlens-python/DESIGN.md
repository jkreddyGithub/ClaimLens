# ClaimLens — Design

FNOL (first-notice-of-loss) claims triage as a production-style Python
agentic service. Spec Kit package: `.specify/memory/constitution.md`,
`specs/001-fnol-triage/{spec,plan,tasks}.md`.

## The one-sentence design

Deterministic rules decide every claim's disposition; the language
model only explains the decision afterwards, from retrieved
coverage-guide citations; a human approves before anything executes;
execution is simulator-only and bound to the fingerprint of the exact
record the human approved.

## Architecture

```
 batch JSON ──► intake ──► enrich ──► validate ──► review ──► approval_gate ──► (END, awaiting human)
                              │           │           │
                         MCP tools   rule engine   disposition (pure fn)
                         (policy,    (C1–C5,       + RAG explanation
                          history,    rule file)    (citations only)
                          guide)
 human decision ──► action ──► simulator executor (APPROVED + fingerprint + not-yet-executed)
 append-only audit at every transition · case store is the system of record
```

LangGraph `StateGraph` (Python): `intake → enrich → validate → review
→ approval_gate`. Approval **re-enters the same graph**: `START`
routes on the decision field straight to `action`, so a resumed run
never re-runs intake. Graph state carries ids and small values only;
the `ClaimCase` aggregate in the case store is the system of record.

## Packages (hexagonal / ports-and-adapters)

| Package | Role | Depends on |
|---|---|---|
| `claimlens_core` | Domain models (Pydantic v2), C1–C5 rule engine, disposition decider, fingerprint, audit, parser; ports as `typing.Protocol`. **Zero AI-framework dependencies.** | pydantic only |
| `claimlens_rag` | Coverage-guide corpus (6 docs) behind one vector-store surface (`add_documents` / `similarity_search_with_score`): **Pinecone** serverless adapter (production, selected by `PINECONE_API_KEY`) or LangChain `InMemoryVectorStore` (local/offline default); real all-MiniLM-L6-v2 embeddings, deterministic lexical fallback (mode surfaced, never hidden) | core, langchain, pinecone (optional) |
| `claimlens_mcp` | Real MCP server (Python SDK, stdio) exposing `policy_lookup`, `claim_history`, `coverage_guide_search`; sync client bridge + port adapters over MCP | core, rag, mcp |
| `claimlens_agents` | LangGraph graph + service; explainer adapters (stub default; OpenAI/Anthropic/Bedrock via LangChain when configured) | core |
| `claimlens_api` | FastAPI surface, demo page, service factory (MCP wiring by default, local wiring for tests) | agents, mcp, rag, evals (smoke) |
| `claimlens_evals` | Golden dataset (15), safety suite (7), citation check, DeepEval harness with deterministic custom metrics | agents, core, deepeval |

## Key design decisions

1. **Rules before model, per claim.** Disposition is a pure function
   of the flag set (no flags → FAST_TRACK; C2/C4/C5 → ADJUSTER_REVIEW;
   any C1/C3 → ESCALATE; strongest first C1 > C3 > C5 > C2 > C4).
   Never batch-averaged.
2. **The explainer cannot decide.** Its return type (`Explanation`)
   has no disposition field. Citations are filtered to passages
   actually retrieved for that claim — retrieved, not remembered.
3. **Tools behind MCP.** Enrichment crosses a real protocol boundary:
   a server subprocess over stdio. Unknown policy returns
   `found=false`; the claim becomes *partial* — data is never invented.
4. **Fingerprint-bound approval.** The proposed action carries the
   SHA-256 of the canonical claim record (derived fields excluded).
   Approval re-checks the fingerprint; the executor checks it again,
   plus APPROVED status, plus not-yet-executed (idempotent).
5. **Malformed input is data, not an exception.** Bad dates/amounts
   and duplicate ids become `data_issues` at parse time and surface
   as C1 data flags. The batch never aborts.
6. **Evals are a gate.** Golden 100% match, safety 7/7, every
   explanation cited — enforced by pytest and by
   `python -m claimlens_evals` (exit code), and exposed live at
   `GET /api/evals/smoke`.
7. **Vector store is an adapter, selected by environment.** The RAG
   layer talks to one two-method surface. Pinecone (official SDK,
   serverless index created on first use, cosine, dimension taken
   from the embeddings in use) is the production backend when
   `PINECONE_API_KEY` is set; the local in-memory store is the
   default, so offline tests and the default install are untouched.
   Upserts carry `source_id` / `title` / `text` as metadata, so
   query results rebuild the exact `Passage` objects the citation
   checker already resolves — the rules engine, dispositions, and
   approval flow never see the difference.

## Safety invariants (each has a test)

- No execution without a human approval.
- Approval executes only the approved claim.
- Double approval is refused; execution count stays 1.
- A rejected claim never executes — even via a direct executor call.
- A record changed after review voids the approval (fingerprint).
- A hostile explainer cannot change a disposition.
- Unknown policy → partial, nothing fabricated.

## Honest labels

- Default explainer is a **deterministic stub** (offline). Real
  providers are wired through LangChain and raise a clear error when
  their package/key is absent — never simulated silently.
- All data is **synthetic**; execution is a **simulator** (no payment
  system exists in this build).
- RAG embeddings: real all-MiniLM-L6-v2 in the verified environment;
  if the model cannot load, a documented deterministic lexical
  embedding takes over and the mode is surfaced in code and tests.
- Pinecone backend: **unit-tested with a mocked Pinecone client
  only** (index creation, upsert metadata, query shape, env-based
  selection — 10 tests, no network). Live verification against a
  real Pinecone index is **pending an API key**; every verified
  number in this project was produced on the local store, and no
  live Pinecone result is claimed.
- Known dependency conflict (real, and it shapes the install):
  deepeval 4.3.4's metadata wants `click<8.4` while every
  huggingface-hub ≥ 1.31 needs `click>=8.4.2`, so the two cannot be
  resolved in one pip pass. The install is therefore two steps
  (project first, deepeval second as the `gate` extra); pip sets
  click 8.3.x for deepeval, and huggingface-hub — which uses click
  only for its CLI — works on every library path exercised. The full
  suite, gate, and live smoke were re-verified in exactly the
  resulting clean-install set. `pip check` reports the hub click
  floor as its single complaint.
- `langchain-community`'s `SentenceTransformerEmbeddings` is
  deprecated upstream in favor of `langchain-huggingface`; the swap
  was attempted and reverted because it force-downgrades
  huggingface-hub below the version transformers 5.x requires.
