# ClaimLens — FNOL Claims Triage, in Three Stacks

> **Rules decide — the AI only explains — a human approves.**

ClaimLens is an agentic service for **first-notice-of-loss (FNOL) claims
triage**. A batch of claim notices goes in; each claim is enriched with
policy data (via MCP tools — an unknown policy is marked *partial*, never
invented), then checked by a **deterministic coverage-rule engine**:

- **C1** coverage · **C2** late report (> 30 days) · **C3** injury ·
  **C4** amount vs. deductible/limit · **C5** fraud indicators

The rules — and only the rules — assign each claim a disposition, per
claim, strongest signal first (C1 > C3 > C5 > C2 > C4):

**FAST_TRACK / ADJUSTER_REVIEW / ESCALATE**

The language model then *explains* the decision, citing only retrieved
coverage-guide passages. Nothing executes until a human approves, and
approval is bound to the **SHA-256 fingerprint of the exact record
reviewed** — change the record and the approval is void. Actions are
**simulator-only**, and every step lands in an append-only audit log.
All data in this repository is **synthetic**.

The same spec (GitHub Spec Kit: constitution → spec → plan → tasks) is
implemented three times, once per stack, and all three editions produce
identical outcomes on the same golden dataset.

## The three editions

| Edition | Stack | Verified results |
|---|---|---|
| [Python / FastAPI](claimlens-python/) | Python, FastAPI, LangGraph, real MCP server (Python SDK), MiniLM RAG, DeepEval gate | pytest **65/65** · golden **15/15** · safety **7/7** · citations **15/15** · DeepEval **15/15** |
| [Spring AI + Spring Boot](claimlens-spring-ai/) | Java 21, Spring Boot 3.5, Spring AI 1.1.8, LangGraph4j, LangChain4j MiniLM RAG | `mvn test` **72/72** · golden **15/15** · safety **7/7** · citations **15/15** |
| [AWS Bedrock / AgentCore](claimlens-agentcore/) | Python, AgentCore Runtime entrypoint (`bedrock-agentcore` SDK), Bedrock Knowledge Base retrieval, Bedrock Converse explainer | pytest **84/84** · golden **15/15** · safety **7/7** · citations **15/15** · DeepEval **15/15** |

Golden 15/15 = FAST_TRACK 3 / ADJUSTER_REVIEW 6 / ESCALATE 6 on the
shared 15-claim golden dataset. In all three editions, the live smoke
test behaves identically: a sample run approves and executes **once**, a
second approve is **refused**, a reject **never executes**, and the audit
log holds **29 events**.

Each edition carries its own complete documentation — start there to run
it:

- **Python:** [claimlens-python/README.md](claimlens-python/README.md) ·
  [DESIGN](claimlens-python/DESIGN.md) ·
  [interview talking points](claimlens-python/docs/interview-talking-points.md)
- **Spring AI:** [claimlens-spring-ai/README.md](claimlens-spring-ai/README.md) ·
  [DESIGN](claimlens-spring-ai/DESIGN.md) ·
  [interview talking points](claimlens-spring-ai/docs/interview-talking-points.md)
- **AgentCore:** [claimlens-agentcore/README.md](claimlens-agentcore/README.md) ·
  [DESIGN](claimlens-agentcore/DESIGN.md) ·
  [interview talking points](claimlens-agentcore/docs/interview-talking-points.md)

## Diagrams

- [Architecture — rich diagram](docs/diagrams/claimlens-rich-diagrams.html)
- [Spring Boot flow](docs/diagrams/claimlens-spring-boot-diagram.html)
- [ClaimLens in one page, plain words](docs/diagrams/claimlens-simple-diagram.html)

## Honest labels

- **Simulator-only actions.** No real claim is ever paid or reserved;
  the action step executes against a simulator, behind the
  fingerprint-bound human approval.
- **Synthetic data.** Claims, policies, and the coverage-guide corpus
  are generated for this project.
- **Dockerfiles are written but were not build-tested** in the build
  sandbox (no Docker CLI was available there); their steps mirror the
  locally verified installs.
- **The AgentCore edition is deploy-ready but not deployed.** Its
  README contains a full 8-step AWS deploy runbook; the runbook was
  **not executed** — no AWS account was connected at build time. The
  Bedrock adapters are contract-tested against fake clients, and the
  edition falls back to local MiniLM retrieval and a deterministic
  stub explainer when no Knowledge Base / model is configured, so the
  full suite runs offline.
- In the Spring AI edition, the MCP tools are exposed as Spring AI
  `@Tool` beans with the MCP client on the classpath, rather than as a
  separate MCP server process (the Python editions run a real MCP
  server).
