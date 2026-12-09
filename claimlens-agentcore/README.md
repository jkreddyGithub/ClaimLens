# ClaimLens — AWS Bedrock / AgentCore Edition

The third stack of ClaimLens, the FNOL (first-notice-of-loss) claims
triage service: **one spec, three implementations** (Python/FastAPI ·
Spring AI + Spring Boot · this one). A LangGraph workflow runs
intake → enrich → validate → review → approval gate → action over
every claim; deterministic C1–C5 coverage rules decide the
disposition (FAST_TRACK / ADJUSTER_REVIEW / ESCALATE); the LLM only
explains, from retrieved citations; a human approves before the
simulator action executes, bound to the SHA-256 fingerprint of the
exact record reviewed.

This edition packages that service for **Amazon Bedrock AgentCore
Runtime** (`bedrock-agentcore` SDK entrypoint), with **Bedrock
Knowledge Bases** as the deployed retrieval adapter and a **Bedrock
Converse** explainer — each behind the same core ports as the local
adapters, selected by environment variables.

> **Honest labels.** Default profile runs **fully offline**: stub
> explainer, local MiniLM retriever, real MCP tool server over stdio.
> All data is **synthetic**; actions are **simulator-only**. This
> edition is **deploy-ready but NOT deployed** — no AWS account is
> connected to the authoring environment, so the deploy runbook
> below is written and reviewed, with every account-side step marked
> **[account-side]**, and nothing here claims a live agent, Knowledge
> Base, or Gateway exists. The Dockerfile is written but was **not
> built** in the authoring sandbox (no Docker CLI there).

## Verified results (this tree, offline profile)

| Check | Result |
|---|---|
| Full pytest (8 packages) | **84 passed** — core 28 · rag 7 · mcp 6 · agents 10 · bedrock 10 · agentcore 9 · api 9 · evals 5 |
| Golden dataset | **15/15** dispositions (FAST_TRACK 3 / ADJUSTER_REVIEW 6 / ESCALATE 6) |
| Safety suite | **7/7** (incl. hostile-LLM and direct-executor cases) |
| Citations | **15/15** explanations carry ≥ 1 retrieved citation |
| DeepEval gate (`python -m claimlens_evals`) | **15/15**, exit code 0 |
| Live smoke via AgentCore entrypoint | sample tallies **FT 1 / AR 3 / ESC 1** (flagged 4, partial 1); approve executes once; second approve refused; reject never executes; **audit = 29 events**; evals_smoke passed |

Exact parity with the Python and Spring AI editions — same spec,
same golden set, same numbers.

## Install ALL packages

Prerequisites: Python 3.12+, git. Everything below is local; no AWS
account or credentials are needed for the default profile.

```bash
cd claimlens-agentcore
python3 -m venv .venv
source .venv/bin/activate

# Step 1 — the project (all eight packages + boto3 + the
# bedrock-agentcore SDK), exact pins from pyproject.toml:
pip install -e .

# Step 2 — the DeepEval gate (dev-only):
pip install -e ".[gate]"
```

Why two steps: deepeval 4.3.4's metadata requires `click<8.4` while
huggingface-hub (used by sentence-transformers) requires
`click>=8.4.2`, so no single joint pip resolution exists. Installed
in this order, pip sets click for deepeval; huggingface-hub uses
click only for its CLI and every library path used here works —
the full suite, gate, and smoke on this page were verified in
exactly the resulting set. (`pip check` reports the hub click floor
as its single complaint; that is expected.)

Sanity check:

```bash
python -m pytest claimlens_core/tests -q    # 28 passed
```

## Run locally — the AgentCore entrypoint

```bash
python -m claimlens_agentcore               # serves :8080
curl -s http://127.0.0.1:8080/ping          # {"status":"Healthy", ...}
```

This is the real AgentCore app server — the same `/invocations` +
`/ping` surface AgentCore Runtime uses in the cloud. Invocations
are JSON payloads dispatched on `action`:

```bash
# wiring report (which adapters are live — read this first)
curl -s -X POST http://127.0.0.1:8080/invocations \
  -d '{"action":"health"}'

# run the bundled sample batch -> tallies FT 1 / AR 3 / ESC 1
curl -s -X POST http://127.0.0.1:8080/invocations \
  -d '{"action":"run_sample"}'

# run your own FNOL batch
curl -s -X POST http://127.0.0.1:8080/invocations \
  -d '{"action":"run","claims":[ ... ]}'

# inspect a run's claims (flags, disposition, explanation, citations)
curl -s -X POST http://127.0.0.1:8080/invocations \
  -d '{"action":"claims","run_id":"<run_id>"}'

# the human gate: approve executes (once); reject never executes.
# Refusals return {"ok":false,"error":...} — the 409 equivalent.
curl -s -X POST http://127.0.0.1:8080/invocations \
  -d '{"action":"approve","claim_id":"CLM-S9"}'
curl -s -X POST http://127.0.0.1:8080/invocations \
  -d '{"action":"reject","claim_id":"CLM-S5"}'

# append-only audit trail for the run (29 events after the above)
curl -s -X POST http://127.0.0.1:8080/invocations \
  -d '{"action":"audit","run_id":"<run_id>"}'

# workflow graph (Mermaid) and the eval-gate smoke
curl -s -X POST http://127.0.0.1:8080/invocations -d '{"action":"graph"}'
curl -s -X POST http://127.0.0.1:8080/invocations -d '{"action":"evals_smoke"}'
```

First invocation is slow (it lazily builds the service: MCP server
subprocess + embedding model load). Subsequent invocations are fast.

### FastAPI parity surface (optional)

The Python edition's FastAPI app is included unchanged for parity
and its demo page:

```bash
uvicorn claimlens_api.app:create_app --factory --port 8000
# demo page at http://127.0.0.1:8000/  ·  docs at /docs
```

## Tests and the eval gate

```bash
python -m pytest            # full suite: 84 tests, all packages
python -m claimlens_evals   # the gate as a command: golden 15/15,
                            # safety 7/7, citations 15/15,
                            # DeepEval 15/15; exit 0 only if all pass
```

Per package: `python -m pytest claimlens_bedrock/tests -q` (Bedrock
adapters, fake boto3 clients — zero AWS calls), `… claimlens_agentcore/tests -q`
(handler + entrypoint), etc.

## Configuration (environment variables)

| Variable | Default | Effect |
|---|---|---|
| `CLAIMLENS_PROVIDER` | `stub` | Explainer: `stub` (offline) · `bedrock` (Converse via boto3) · `openai` / `anthropic` (via LangChain, needs the partner package + key) |
| `CLAIMLENS_BEDROCK_MODEL_ID` | `us.amazon.nova-lite-v1:0` | Converse model / inference profile when provider=bedrock (a Claude profile id works unchanged) |
| `CLAIMLENS_KB_ID` | *(unset)* | Set → retrieval via that Bedrock Knowledge Base. Unset → local MiniLM retriever (mode reported by the health action) |
| `CLAIMLENS_TOOLS` | `mcp` | Enrichment tools: `mcp` (real MCP server subprocess) · `local` (in-process stores; tests/demos) |
| `AWS_REGION` / `AWS_DEFAULT_REGION` | `us-east-1` | Region for the Bedrock clients |
| `OPENAI_API_KEY` / `ANTHROPIC_API_KEY` | — | Only for those providers |

Deployed profile = `CLAIMLENS_PROVIDER=bedrock` + `CLAIMLENS_KB_ID=<kb id>`
(+ optionally `CLAIMLENS_BEDROCK_MODEL_ID`). Nothing else changes:
the decision path never depends on the provider.

## Docker route

The image is the AgentCore Runtime packaging (ARM64, :8080):

```bash
docker build --platform linux/arm64 -t claimlens-agentcore .
docker run --rm -p 8080:8080 claimlens-agentcore
curl -s http://127.0.0.1:8080/ping
```

Written and reviewed; **not built in the authoring sandbox** (no
Docker CLI). Its steps mirror the verified local install; the
DeepEval gate deps are deliberately excluded from the image.

## Deploy runbook — AWS Bedrock AgentCore **[account-side]**

> Every step in this section runs against **your AWS account** and
> was **not executed** during authoring. Estimated time: 45–60 min.
> Region: `us-east-1` throughout (Bedrock model/KB availability is
> regional — keep agent, KB, and model in one region).

**Prerequisites [account-side]:** an AWS account with permissions to
create IAM roles, S3 buckets, a Bedrock Knowledge Base, and an
AgentCore Runtime; model access enabled for the chosen foundation
model (Bedrock console → Model access); AWS CLI v2 configured;
Docker running locally (for the toolkit's image build).

**Step 1 — Create the Knowledge Base [account-side].**
```bash
aws s3 mb s3://<your-bucket>-claimlens-kb
aws s3 sync deploy/kb/ s3://<your-bucket>-claimlens-kb/coverage-guide/
```
Then in the Bedrock console → Knowledge Bases → Create: name
`claimlens-coverage-guide`, a new service role, data source = the
S3 prefix above (the `*.metadata.json` sidecars attach `source_id`
and `title` to each document — that is what keeps deployed
citations identical to local ones), embeddings model = Titan Text
Embeddings V2, vector store = quick-create OpenSearch Serverless.
Create, then **Sync** the data source and note the **Knowledge Base
ID** when ingestion completes. (CLI equivalent: `aws bedrock-agent
create-knowledge-base` + `create-data-source` +
`start-ingestion-job`, after creating the OpenSearch Serverless
collection and its access policies.)

**Step 2 — Create the runtime execution role [account-side].**
Role `ClaimLensAgentCoreExecutionRole` (trusted principal:
`bedrock-agentcore.amazonaws.com`) with a policy scoped to: ECR
image pull, CloudWatch log creation/writes for the agent,
`bedrock:InvokeModel` on the one model ARN, and `bedrock:Retrieve`
on the one Knowledge Base ARN from step 1. Nothing else — see
DESIGN.md "IAM boundaries".

**Step 3 — Install the starter toolkit [local].**
```bash
pip install bedrock-agentcore-starter-toolkit
```

**Step 4 — Configure [local + account-side].**
```bash
agentcore configure -e claimlens_agentcore/app.py -n claimlens
```
Accept the ARM64/Docker defaults; select the step-2 execution role
and your region. This fills the placeholders in
`.bedrock_agentcore.yaml` (a pre-filled copy is checked in so the
shape is reviewable).

**Step 5 — Set the deployed profile [account-side].**
On the runtime (AgentCore console → your agent → Environment
variables, or the UpdateAgentRuntime API), set:
`CLAIMLENS_PROVIDER=bedrock`, `CLAIMLENS_KB_ID=<step-1 id>`,
optionally `CLAIMLENS_BEDROCK_MODEL_ID=<profile id>`.

**Step 6 — Launch [account-side].**
```bash
agentcore launch        # builds the ARM64 image, pushes to ECR,
                        # creates the runtime, fills agent_arn in
                        # .bedrock_agentcore.yaml
agentcore status
```

**Step 7 — Invoke and verify against the local baseline [account-side].**
```python
import boto3, json, uuid
client = boto3.client("bedrock-agent-runtime", region_name="us-east-1")
session = str(uuid.uuid4()) + "-claimlens"   # >= 33 chars; reuse it
                                             # for the whole flow so
                                             # run + approve share state
def invoke(payload):
    r = client.invoke_agent_runtime(
        agentRuntimeArn="<agent_arn from step 6>",
        runtimeSessionId=session,
        payload=json.dumps(payload).encode())
    return json.loads(r["response"].read())

print(invoke({"action": "health"}))       # rag: bedrock-kb, provider: bedrock
print(invoke({"action": "run_sample"}))   # tallies FT 1 / AR 3 / ESC 1
print(invoke({"action": "approve", "claim_id": "CLM-S9"}))   # EXECUTED
print(invoke({"action": "approve", "claim_id": "CLM-S9"}))   # ok: false
print(invoke({"action": "audit", "run_id": "<run_id>"}))     # count: 29
```
Same tallies and audit count as the local smoke = the deployment
changed the adapters, not the behavior.

**Step 8 — Teardown [account-side].**
```bash
agentcore destroy                          # removes the runtime + ECR image
aws bedrock-agent delete-knowledge-base --knowledge-base-id <id>
# then delete the OpenSearch Serverless collection, empty + delete
# the S3 bucket, and delete ClaimLensAgentCoreExecutionRole.
```

**Tools in production:** the MCP server currently runs over stdio
inside the agent container (correct, and what local mode verifies).
The production topology hosts it as a Lambda and registers it as an
MCP target on an **AgentCore Gateway** — see DESIGN.md. That step is
a transport change behind the same tool contracts; it is documented,
not pre-built, and nothing in the wiring report claims otherwise.

## Project layout

```
claimlens_core/      domain, C1–C5 engine, ports, fingerprint, audit (reused)
claimlens_rag/       local MiniLM RAG + the coverage-guide corpus (reused)
claimlens_mcp/       real MCP server + client adapters (reused)
claimlens_agents/    LangGraph graph, explainers, approval re-entry (reused)
claimlens_bedrock/   NEW: Knowledge Base Retrieve adapter, Converse
                     explainer, profile factories (fake-client tested)
claimlens_agentcore/ NEW: wiring factory, invocation handler,
                     BedrockAgentCoreApp entrypoint
claimlens_api/       FastAPI parity surface + demo page (reused)
claimlens_evals/     golden / safety / citation suites + DeepEval gate (reused)
deploy/kb/           KB ingestion bundle: corpus + metadata sidecars
data/  rules/        synthetic policies/history/samples; versioned rules v2026.1
specs/  .specify/    the SpecKit package (one spec, three stacks)
Dockerfile           ARM64 AgentCore image (written, not built here)
.bedrock_agentcore.yaml   starter-toolkit config (placeholders marked)
```

See **DESIGN.md** for the AgentCore architecture (Runtime, Knowledge
Bases, Gateway path, IAM boundaries) and
**docs/interview-talking-points.md** for the Bedrock/AgentCore
talking points.
