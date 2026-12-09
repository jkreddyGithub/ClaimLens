# ClaimLens (AgentCore Edition) — Interview Talking Points

How to answer common questions from this build. Every claim below is
backed by code and a test in this repo. The shared ClaimLens answers
(guardrails, evals, MCP, RAG) live in the Python edition's talking
points; this file covers what the **AWS Bedrock / AgentCore** stack
adds. One honesty rule runs through all of it: this edition is
**deploy-ready and locally verified — it has not been deployed**
(no AWS account was connected when it was built), and saying so
plainly is part of the answer.

## "Have you deployed an agent on AWS Bedrock AgentCore?"

I've built and packaged an agent for AgentCore Runtime end-to-end:
a `BedrockAgentCoreApp` entrypoint, the ARM64 container the runtime
requires, the starter-toolkit config, and a written deploy runbook
(IAM execution role, Knowledge Base creation, `agentcore launch`,
invocation, teardown). The full behavior — golden 15/15, safety 7/7,
live approve/reject smoke — is verified locally through the actual
AgentCore server (`POST /invocations` on :8080, the same surface the
runtime uses). What I have *not* done is run `agentcore launch`
against a live account, and I say that upfront: the deploy steps are
written and reviewed, not executed.

## "How does AgentCore Runtime invoke an agent?"

The runtime POSTs a JSON payload to the container's `/invocations`
endpoint (the SDK serves it, plus `/ping` for health). My entrypoint
is one decorated function that dispatches on an `action` field —
run, approve, reject, audit — because claims triage isn't a chat:
the human approval gate is an invocation, not a UI event. Two design
points: the service builds **lazily on first invocation** (import
must be side-effect free — no MCP subprocess or model load at cold
start), and the handler is a pure dispatch over the application
service, so the deployed path and the tested path are the same code.

## "Bedrock Knowledge Bases — how did you wire retrieval?"

Behind the same `RagPort` protocol as the local retriever. The
adapter calls the Retrieve API (`bedrock-agent-runtime`) and maps
results to the core `Passage` type. The corpus that goes into the KB
is the same six coverage-guide documents the local profile embeds,
uploaded to S3 with **metadata sidecars** so each document carries
its `source_id` — a citation like `[injury]` means the same document
in local and deployed runs, and my citation eval (every explanation
cites ≥1 retrieved passage) stays meaningful after deployment.
Selection is one env var, `CLAIMLENS_KB_ID`; unset, the system
falls back to the local MiniLM retriever and *reports that* in its
health output — no silent simulation of a managed service.

## "Which Bedrock API do you use for generation, and why?"

The **Converse API** — one request shape across model families, so
swapping Nova for Claude is a model-id env var, not new code. The
explainer uses it under a tight contract: the prompt contains only
the deterministic flags and the retrieved passages, states the
decision is already made, and asks for a machine-readable CITATIONS
line; afterwards citations are **filtered to the retrieved set** in
code. The deeper guardrail is structural: the explainer's return
type has no disposition field, so the model cannot carry a decision
regardless of what it generates — the hostile-LLM safety test (a
model told to override the routing) passes against that type, not
against prompt wording.

## "How do tools work in the deployed topology? AgentCore Gateway?"

Locally the tools are a real MCP server over stdio —
`policy_lookup`, `claim_history`, `coverage_guide_search` — and the
agent's ports are adapters over MCP calls. The production move is
transport, not tools: host the MCP server as a Lambda, register it
as an **MCP target on an AgentCore Gateway**, and the agent calls
the Gateway endpoint. That buys the tool boundary its own IAM-scoped
identity, downstream credential handling, and one audit point for
tool calls. I documented that topology in DESIGN.md and deliberately
did *not* fake it locally — the wiring report says `tools: mcp`
(stdio), never "gateway".

## "What IAM does the agent need?"

Least privilege, split by principal (the runbook creates them): the
runtime execution role gets `bedrock:InvokeModel` on the one
configured model and `bedrock:Retrieve` on the one configured KB —
no data-plane access to policy systems, no write APIs. The KB
service role reads only the corpus S3 prefix. The human approver
gets `InvokeAgentRuntime` on the one agent. The agent code holds no
credentials; boto3 resolves the execution role. In tests, boto3
clients are injected fakes — contracts verified with zero AWS calls.

## "State: where does a run live in AgentCore?"

Honestly: in process memory in this build, behind a `CaseStore`
port — the same contract as my other editions' servers. AgentCore
Runtime sessions are the continuity unit, so a run and its approval
must land in the same session here. The production step is a
DynamoDB adapter behind that port plus the runtime session id on
the invocation — a one-adapter change, and naming that boundary
precisely is the point of ports-and-adapters.

## "How do you evaluate an agent before deploying it?"

The eval gate is stack-independent, which is the argument for the
ports: golden dataset (15 claims, exact dispositions), a 7-case
safety suite, and a citation check run identically on all three
ClaimLens stacks, wrapped in a DeepEval harness with deterministic
custom metrics (no LLM judge for exact properties). This edition
hits the same numbers — 84 tests green, gate exit 0, and the live
smoke through the AgentCore entrypoint reproduces the other
editions' tallies and the 29-event audit trail exactly. Parity is
the proof the cloud adapters didn't change the behavior.

## "What would you do on day one with a real account?"

Run the runbook: create the KB from `deploy/kb/`, launch with the
starter toolkit, flip three env vars (`CLAIMLENS_KB_ID`,
`CLAIMLENS_PROVIDER=bedrock`, model id), re-run the same smoke
against `InvokeAgentRuntime`, and compare tallies and audit counts
to the local baseline. Then the DynamoDB case store, Gateway for
the tools, and CloudWatch traces keyed by run id.
