# ClaimLens — Design (AWS Bedrock / AgentCore Edition)

FNOL (first-notice-of-loss) claims triage, third stack of one spec.
The domain design is identical to the Python and Spring AI editions —
this document covers what this edition adds: the AgentCore
architecture. Spec Kit package: `.specify/memory/constitution.md`,
`specs/001-fnol-triage/{spec,plan,tasks}.md`.

## The one-sentence design

Deterministic rules decide every claim's disposition; the language
model only explains the decision afterwards, from retrieved
coverage-guide citations; a human approves before anything executes;
execution is simulator-only and bound to the fingerprint of the exact
record the human approved. This edition packages that service for
**Amazon Bedrock AgentCore Runtime**, with **Bedrock Knowledge
Bases** for retrieval and **Bedrock Converse** for explanations —
each behind the same core ports, selected by environment.

## What runs where

```
                        AWS account (deployed profile)
 ┌───────────────────────────────────────────────────────────────┐
 │  AgentCore Runtime (ARM64 container, this repo's Dockerfile)  │
 │    BedrockAgentCoreApp  ── POST /invocations, GET /ping       │
 │    handler ──► LangGraph graph ──► core rules (unchanged)     │
 │         │              │                                      │
 │         │              ├─ ExplainerPort ──► Bedrock Converse  │
 │         │              │      (Nova / Claude, IAM-signed)     │
 │         │              └─ RagPort ──► Bedrock Knowledge Base  │
 │         │                     Retrieve API ──► S3 corpus +    │
 │         │                     OpenSearch Serverless index   │
 │         └─ MCP tools ──► AgentCore Gateway (MCP target) ──►   │
 │                          policy / history systems             │
 │  IAM execution role: bedrock:InvokeModel,                     │
 │  bedrock:Retrieve, gateway invoke — nothing else              │
 └───────────────────────────────────────────────────────────────┘
        ▲                                   ▲
        │ InvokeAgentRuntime                │ human approve/reject
   intake systems                    are invocations too — the
   (run action)                      gate is a payload, not a UI
```

Locally (the verified profile), the same container entrypoint runs
on a laptop: MCP over stdio instead of Gateway, local MiniLM
retrieval instead of the Knowledge Base, stub explainer instead of
Converse. The graph, rules, gate, and audit are byte-identical.

## AgentCore Runtime

- **Entrypoint** (`claimlens_agentcore/app.py`): a
  `BedrockAgentCoreApp` with one `@app.entrypoint` function. The
  runtime POSTs invocation payloads to `/invocations`; the SDK
  routes them to the entrypoint and returns its dict. `/ping` is the
  SDK's health endpoint. The service builds lazily on first
  invocation — import has no side effects, which the runtime's cold
  start rewards and a test asserts.
- **Statelessness contract, stated honestly:** AgentCore Runtime
  sessions are the unit of continuity. This build keeps the case
  store in process memory (as do the other editions' servers), so a
  run and its approve/reject must land in the same runtime session;
  the invocation payload is where a production build would carry a
  session id and swap the `CaseStore` port for DynamoDB — the port
  exists precisely so that change touches one adapter.
- **Packaging:** ARM64 container (AgentCore requires linux/arm64),
  port 8080, runtime deps only — the DeepEval gate is dev-only and
  stays out of the image. `.bedrock_agentcore.yaml` is the starter
  toolkit's config, checked in with placeholders marked.

## Bedrock Knowledge Bases (retrieval)

- The coverage-guide corpus is the same six documents the local
  retriever embeds. In the deployed profile they are uploaded to S3
  with metadata sidecars (`deploy/kb/*.metadata.json`) and ingested
  into a Knowledge Base (S3 data source → chunking → embeddings →
  OpenSearch Serverless vector index, per the runbook).
- `BedrockKnowledgeBaseRag` calls the Retrieve API
  (`bedrock-agent-runtime`) and maps results back to core `Passage`
  objects. Source-id derivation prefers ingestion metadata, then the
  S3 key stem — so a citation `[injury]` means the same document in
  every profile, and the citation eval stays meaningful deployed.
- Selection is environmental: `CLAIMLENS_KB_ID` set → KB; unset →
  local MiniLM retriever, and the active mode is reported by the
  health action. There is no silent simulation of a KB.

## Bedrock Converse (explanation)

- `BedrockConverseExplainer` calls the Converse API
  (`bedrock-runtime`) with the same prompt the LangChain explainer
  uses: flags + retrieved passages only, "the decision has already
  been made — do not change it", citations by source id, machine-
  readable CITATIONS line. Model id from
  `CLAIMLENS_BEDROCK_MODEL_ID` (default: the Amazon Nova Lite
  inference profile; a Claude profile works unchanged).
- The safety shape is type-level, not prompt-level: the explainer's
  return type has no disposition field, and citations are filtered
  to the retrieved set after generation. The hostile-LLM safety case
  (a model instructed to override the routing) passes against this
  contract in every edition.

## AgentCore Gateway (production path for tools — documented, not faked)

Locally and in this repo's verified runs, the three tools
(`policy_lookup`, `claim_history`, `coverage_guide_search`) are a
real MCP server over stdio, as in the other editions. The production
topology replaces the transport, not the tools:

- The MCP server is deployed as a Lambda function (or an AgentCore
  Runtime micro-agent) and registered as an **MCP target on an
  AgentCore Gateway**; the triage agent calls the Gateway's MCP
  endpoint instead of spawning a subprocess.
- Gateway gives the tool boundary its own IAM-scoped identity,
  credential handling for downstream systems, and a single audit
  point for tool calls — the reasons MCP was chosen as the boundary
  in the first place.
- Nothing in this repo claims a Gateway exists: no gateway id is
  configured anywhere, and the wiring report says `tools: mcp`
  (stdio) or `tools: local`, never "gateway".

## IAM boundaries (runbook step 2 creates these)

| Principal | Permissions | Explicitly NOT |
|---|---|---|
| AgentCore execution role | `bedrock:InvokeModel` (the configured model only), `bedrock:Retrieve` (the configured KB only), ECR pull, CloudWatch logs | No data-plane access to policy systems; no `bedrock:*`; no write APIs |
| Gateway role (production path) | Invoke the tool Lambda / target only | No model or KB access |
| KB service role | Read the corpus S3 prefix; create/query the OpenSearch Serverless collection | No access to claim data |
| Human approver | `bedrock-agentcore:InvokeAgentRuntime` on this agent | Cannot change rules, corpus, or model config |

The agent itself holds no AWS credentials in code — boto3 resolves
the execution role at runtime. Locally, the same code resolves the
standard boto3 chain, which is why the offline tests inject fake
clients instead of relying on ambient credentials.

## Packages (hexagonal / ports-and-adapters)

| Package | Role |
|---|---|
| `claimlens_core` | Domain, C1–C5 engine, decider, fingerprint, audit, ports. Zero AI-framework deps. (reused) |
| `claimlens_rag` | Local MiniLM RAG over the corpus — offline retrieval default; the KB's content source. (reused) |
| `claimlens_mcp` | Real MCP server + client adapters for the three tools. (reused) |
| `claimlens_agents` | LangGraph graph + service; stub/LangChain explainers; approval re-entry. (reused) |
| `claimlens_bedrock` | **New.** KB Retrieve adapter + Converse explainer behind the ports; profile factories. |
| `claimlens_agentcore` | **New.** Wiring factory, invocation handler, AgentCore entrypoint. |
| `claimlens_api` | FastAPI surface (parity/demo). (reused) |
| `claimlens_evals` | Golden 15, safety 7, citation check, DeepEval gate. (reused) |

## Safety invariants (each has a test)

- No execution without a human approval.
- Approval executes only the approved claim.
- Double approval is refused; execution count stays 1.
- A rejected claim never executes — even via a direct executor call.
- A record changed after review voids the approval (fingerprint).
- A hostile explainer cannot change a disposition.
- Unknown policy → partial, nothing fabricated.

## Honest labels

- **Not deployed.** No AWS account is connected to the authoring
  environment. The deploy runbook in the README is written and
  locally reviewed; every account-side step is marked as such, and
  nothing in this repo or its docs claims a live agent, KB, or
  gateway exists.
- Default explainer is a **deterministic stub** (offline); default
  retrieval is the local MiniLM retriever. Bedrock adapters are
  unit-tested against fake boto3 clients (contracts verified; AWS
  behavior is exercised only in a real deployment).
- All data is **synthetic**; execution is a **simulator**.
- The Dockerfile is written but was **not built** in the authoring
  sandbox (no Docker CLI); its steps mirror the verified local
  install.
- Dependency note (real, and it shapes the install): deepeval
  4.3.4 wants `click<8.4` while huggingface-hub needs
  `click>=8.4.2`; the install is two steps (project, then the
  `gate` extra), as in the Python edition.
