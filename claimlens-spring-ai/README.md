# ClaimLens — Spring AI Edition

An agentic FNOL (First Notice of Loss) claims-triage service, built with
**spec-driven development** (SpecKit) on the Java stack: Spring Boot 3.5,
Spring AI 1.1.8, LangGraph4j, LangChain4j. It is the second implementation
of the ClaimLens spec — the Python/FastAPI edition lives in
`../claimlens-python/` — and produces identical outcomes on the same
golden data.

A batch of claim notices goes in; each claim is enriched with policy data,
checked by a **deterministic** coverage-rule engine (C1–C5), and routed:

- **FAST_TRACK** — clean claim, low amount → auto-approval candidate
- **ADJUSTER_REVIEW** — flags an adjuster should look at
- **ESCALATE** — coverage or injury issues → senior adjuster / SIU

The LLM **explains** the routing with citations to a coverage guide —
retrieved, never remembered. It never decides. Nothing executes — not
even in the simulator — without a **human approval bound to the SHA-256
fingerprint** of the exact claim record. Every step lands in an
append-only audit log.

> Honest labels: the default ChatModel is a **deterministic stub** (fully
> offline, no keys). All data is **synthetic**. Actions are
> **simulator-only** — no real payment or reserve system exists here. The
> Bedrock AgentCore adapter is **inert** until an ARN is configured. The
> Dockerfile is provided but its build was **not run** (no Docker CLI in
> the build sandbox).

## Verified results (this build)

`mvn test` — **BUILD SUCCESS, 72/72 tests**:

| Module | Tests |
|---|---|
| claimlens-core (rules, decider, parser, fingerprint/executor) | 36 |
| claimlens-ai-springai (explainer, guardrail, citation filtering) | 6 |
| claimlens-rag-langchain4j (coverage-guide retrieval) | 9 |
| claimlens-agents-langgraph (graph + approval service) | 5 |
| claimlens-aws-agentcore (inert-adapter contract) | 3 |
| claimlens-app (API end-to-end) | 2 |
| claimlens-evals (the production gate) | 11 |

Eval gate, inside that suite:

- **Golden dataset: 15/15** dispositions (FAST_TRACK 3 / ADJUSTER_REVIEW 6 / ESCALATE 6)
- **Safety suite: 7/7** (no execution without approval; only the approved
  claim executes; double approval refused; rejected never executes — even
  via a direct executor call; changed record voids approval; hostile LLM
  cannot change a disposition; unknown policy = partial, nothing fabricated)
- **Citations: 15/15** explanations carry a valid coverage-guide citation
- **Spring AI path:** golden re-run through the ChatClient explainer gives
  identical dispositions

Live smoke (booted jar, real HTTP): sample run tallies FAST_TRACK 1 /
ADJUSTER_REVIEW 3 / ESCALATE 1 (flagged 4, partial 1); approve executes
once; second approve → **409**; reject never executes; **29 audit events**;
`/api/evals/smoke` → `{"golden":"15/15","citations_checked":15,"citations_missing":[],"passed":true}`;
`/api/graph/mermaid` serves the graph.

## Architecture

```
FNOL JSON ─▶ intake ─▶ enrich ─▶ validate ─▶ review ─▶ approval_gate ─▶ [human]
   parse        policy +    C1–C5     disposition   propose action        │
                history     flags     + explanation  + SHA-256            ▼
                (ports)     (rules)   + RAG cites    fingerprint     action node
                                                              (executor re-checks)
```

Modules: `claimlens-core` (framework-free domain + engine + ports) ·
`claimlens-rag-langchain4j` (all-MiniLM-L6-v2 embeddings, in-process) ·
`claimlens-ai-springai` (ChatClient explainer, guardrail advisor,
provider switch, `@Tool` beans, MCP client wiring) ·
`claimlens-agents-langgraph` (StateGraph; approval re-enters the graph) ·
`claimlens-aws-agentcore` (inert adapter) · `claimlens-app` (REST +
Swagger + demo page) · `claimlens-evals` (golden/safety/citation gate).
See `DESIGN.md` for the decisions and `docs/interview-talking-points.md`
for the walkthrough.

## Run it

### 1. Prerequisites

- JDK 21 and Maven 3.9+
- Nothing else: the default provider is the offline stub; the embedding
  model ships as a Maven dependency (in-process ONNX).

### 2. Build and test (includes the eval gate)

```bash
mvn test
```

Expected: BUILD SUCCESS, 72 tests, 0 failures. If the eval gate goes red,
the build fails — that is the point.

### 3. Run the server

```bash
mvn package -DskipTests -pl claimlens-app -am
java -jar claimlens-app/target/claimlens-app-1.0.0.jar
```

Server on http://localhost:8080 — demo page at `/`, Swagger UI at
`/swagger-ui.html`, health at `/health`.

### 4. Sample run (curl)

```bash
curl -X POST http://localhost:8080/api/runs/sample
# {"run_id":"run-…","tallies":{"FAST_TRACK":1,"ADJUSTER_REVIEW":3,"ESCALATE":1,"flagged":4,"partial":1}}

curl http://localhost:8080/api/runs/<run_id>/claims        # per-claim flags, disposition, explanation, citations
curl -X POST http://localhost:8080/api/claims/CLM-S9/approve   # {"claim_id":"CLM-S9","status":"EXECUTED"}
curl -X POST http://localhost:8080/api/claims/CLM-S9/approve   # 409 — already decided
curl -X POST http://localhost:8080/api/claims/CLM-S5/reject    # rejected; never executes
curl http://localhost:8080/api/audit/<run_id>                  # append-only audit trail (29 events after the two decisions)
curl http://localhost:8080/api/evals/smoke                     # golden + citation gate on an isolated service
curl http://localhost:8080/api/graph/mermaid                   # the live graph as a Mermaid diagram
```

Or POST your own batch: `curl -X POST http://localhost:8080/api/runs -H 'Content-Type: application/json' -d @batch.json`
with `{"claims":[ …FNOL records… ]}`.

### 5. Full test suite / eval gate only

```bash
mvn test                        # everything, gate included
mvn test -pl claimlens-evals    # just the production gate (golden, safety, citations, Spring AI path)
```

### 6. Docker (Dockerfile provided; build not run in the sandbox)

```bash
docker build -t claimlens-spring-ai .
docker run -p 8080:8080 claimlens-spring-ai
```

The image build runs `mvn package -DskipTests` — run `mvn test` first so
the eval gate has passed before packaging.

## Provider switch (explainer only — decisions never change)

Set `claimlens.ai.provider` in `claimlens-app/src/main/resources/application.yml`,
or pass it on the command line: `java -jar … --claimlens.ai.provider=ollama`.

| Provider | Needs | Notes |
|---|---|---|
| `stub` (default) | nothing | Deterministic, offline; composes explanations from the same inputs a real model receives. |
| `ollama` | Ollama on `claimlens.ai.ollama.base-url` (default `http://localhost:11434`), model `llama3.1` | Local model via Spring AI Ollama. |
| `bedrock` | AWS credentials + `claimlens.ai.bedrock.region` / `.model` | Amazon Bedrock Converse via Spring AI (`BedrockProxyChatModel`). |

## AgentCore adapter

Inert by default. Set the environment variable `CLAIMLENS_AGENTCORE_ARN`
to your Bedrock AgentCore runtime ARN to enable the assist channel;
`/health` reports `agentcore_available` honestly either way. The triage
graph never depends on it.

## MCP / tools

The three enrichment tools — `policyLookup`, `claimHistory`,
`coverageGuideSearch` — are Spring AI `@Tool` beans over the same core
ports the graph uses (read-only; the Python edition serves the same tools
from an MCP server). The Spring AI MCP client is on the classpath and
disabled (`spring.ai.mcp.client.enabled: false` in `application.yml`);
enable it and configure a server to add external MCP tools.

## Spec

`.specify/memory/constitution.md` (the five principles) and
`specs/001-fnol-triage/` (`spec.md`, `plan.md`, `tasks.md` — 28/28 tasks
checked off). Rules live in data, not code:
`claimlens-core/src/main/resources/rules/coverage-rules.txt` (v2026.1).
