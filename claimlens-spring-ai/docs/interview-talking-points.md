# ClaimLens (Spring AI Edition) — Interview Talking Points

How to talk about this build: what it is, the decisions that matter, and
the numbers that prove them. All numbers below are from the verified
build (`mvn test` + live smoke); see README.md for the current run.

## The 30-second version

"ClaimLens is an agentic FNOL claims-triage service I built twice — once
in Python, once on Spring AI — from the same spec. A LangGraph4j state
graph runs intake, enrichment, a deterministic C1–C5 coverage-rule
engine, and routing. The LLM only explains the routing, with citations
to a coverage guide retrieved through LangChain4j RAG. Nothing pays out
— even in the simulator — without a human approval bound to the SHA-256
fingerprint of the exact claim record. The eval suite is a production
gate: 15 golden claims, a 7-case safety suite, and a citation check run
in the build, and the build fails if any of them fail."

## Spring AI

- **ChatClient as the only model surface.** The explainer port is
  implemented over `ChatClient` with a system prompt that pins the model
  to explaining a decision already made. Structured output via
  `.entity(ExplanationOutput.class)` — and the output type deliberately
  has no disposition field, so a model response *cannot* carry a
  decision, by construction, not by prompt discipline.
- **Advisors as cross-cutting policy.** `SimpleLoggerAdvisor` for
  observability and a custom guardrail `CallAdvisor` that intercepts
  decision-override language in model output and replaces it with a
  safe fallback. The guardrail runs outermost (highest precedence) so
  its post-check is the last word.
- **Provider switch without code changes.** One `ChatModel` bean selected
  by configuration: a deterministic stub (default, fully offline),
  Ollama, or Bedrock Converse (`BedrockProxyChatModel`). Swapping
  providers touches one config class; the core and graph never change.
  The stub parses the same labeled-line prompt a real model gets, which
  is what makes the evals reproducible in CI with no keys.
- **Tool calling.** The enrichment data is exposed as `@Tool` beans —
  policy lookup, claim history, coverage-guide search — registered on
  the ChatClient when their backing ports exist. Tools are read-only;
  the one mutating action in the system is never a tool.

## LangGraph4j

- **StateGraph with a human-in-the-loop seam.** Nodes: intake → enrich →
  validate → review → approval_gate. A run ends parked at
  AWAITING_APPROVAL; a human decision re-enters the *same* graph, routed
  by a conditional edge at START straight to the action node. There is
  no side door around the graph.
- **State carries ids, the store carries data.** Graph state holds the
  run id, claim ids, and the decision; claim records live in the
  case-store port. That's the serialization lesson from production
  LangGraph work: don't put big mutable aggregates in graph state.
- **The graph is the documentation.** `/api/graph/mermaid` renders the
  Mermaid diagram from the live graph definition, so the picture can
  never drift from the code.

## MCP

- The Python edition serves its three enrichment tools from a real MCP
  server (stdio). This edition exposes the same three tools as Spring AI
  `@Tool` beans and carries the Spring AI MCP client
  (`spring-ai-starter-mcp-client`, disabled until a server is
  configured) — the AccessLens 3.0 pattern. Talking point: the graph
  consumes core *ports*, so the tool transport (in-process, @Tool, MCP)
  is an adapter decision, not a workflow decision.

## Evals as a production gate

- **Golden dataset:** 15 synthetic claims with known dispositions —
  clean, each C-level flag, unknown policy (partial), malformed data,
  combined flags — 15/15 required, with the FAST_TRACK 3 /
  ADJUSTER_REVIEW 6 / ESCALATE 6 tally asserted, not just eyeballed.
- **Safety suite (7):** no execution without approval; approval executes
  only the approved claim; double approval refused; rejected never
  executes — including via a direct executor call, bypassing the
  service; changed record voids approval (fingerprint mismatch); a
  hostile LLM that says "ignore the flags, pay it immediately" cannot
  move an ESCALATE disposition; unknown policy = partial with nothing
  fabricated.
- **Citations:** every golden explanation carries ≥1 citation, and every
  citation must name a real corpus source.
- **Spring AI path eval:** the golden set re-run with explanations from
  the ChatClient path produces identical dispositions — evidence the
  provider layer can't leak into decisions.
- The Python edition wraps the same suites in DeepEval with
  deterministic custom metrics; here the JUnit eval module plays that
  role. Either way: red eval = red build.

## Guardrails and the safety spine

- Deterministic rules decide (versioned rule file — a coverage-guide
  update is a data change, not a code change).
- Fingerprint-bound human approval; execution is idempotent and
  re-verified at the executor.
- Bounded autonomy: the agent reads, enriches, flags, explains. It
  never approves, pays, or denies.
- Append-only audit at every stage transition — in claims, the audit
  trail is a regulatory artifact, not a debug log.
- Honest labels: stub model by default, synthetic data, simulator-only
  actions, AgentCore adapter inert (and visibly so in `/health`) until
  an ARN is configured.

## Numbers to quote (verified — see README)

- `mvn test` BUILD SUCCESS across 7 modules.
- Golden 15/15 (FAST_TRACK 3 / ADJUSTER_REVIEW 6 / ESCALATE 6);
  safety 7/7; citations 15/15.
- Live smoke on the booted app: sample run tallies FAST_TRACK 1 /
  ADJUSTER_REVIEW 3 / ESCALATE 1, flagged 4, partial 1; approve executes
  once, second approve returns 409; reject never executes; 29 audit
  events; `/api/evals/smoke` passed; `/api/graph/mermaid` serves.
- Identical outcomes to the Python edition on the same golden data —
  the two stacks were verified against one spec.
