# ClaimLens Constitution

ClaimLens is an agentic service for first-notice-of-loss (FNOL) claims triage:
intake → policy enrichment → deterministic coverage rules → routing disposition →
LLM explanation with citations → human approval gate → simulator action.

These principles are non-negotiable. Every plan must pass a Constitution Check
against them; every implementation task is judged by them.

## Principles

1. **Deterministic rules decide; the LLM only explains.**
   Coverage flags and the routing disposition are computed by a deterministic,
   versioned rule engine. The explanation port is type-enforced so a model
   response cannot carry or change a disposition. The decision is computed
   before any model call is made.

2. **A human gate stands before any money movement.**
   No payment or reserve action executes without an explicit human approval
   bound to the SHA-256 fingerprint of the exact claim record approved.
   If the record changes after approval, the approval is void.

3. **Bounded autonomy, granted per action.**
   The agent may read, enrich, flag, and explain on its own. It may never
   approve, pay, or deny on its own. Tools are allowlisted and read-only
   except the simulator action, which sits behind the approval gate.

4. **Evals are a production gate, not a report.**
   A golden dataset with known dispositions and a safety suite run in the
   build (JUnit eval module in this edition; pytest + DeepEval in the
   Python edition). If an eval fails, the build fails. The safety suite
   must include a hostile-LLM case proving the model cannot change a
   disposition.

5. **The audit log is append-only and complete.**
   Every stage transition of every claim is recorded. In claims, the audit
   trail is a regulatory artifact, not a debugging aid.

6. **Honest labels, synthetic data, simulator-only actions.**
   Default profile runs fully offline with a deterministic stub model.
   All claims and policies are synthetic. No real claimant data, no real
   payment rails. Anything not implemented is reported as unavailable,
   never simulated silently.

7. **Spec before code; modular by construction.**
   Work follows the SpecKit chain — constitution → specify → plan → tasks →
   implement. Modules are built and tested one at a time, in dependency
   order; a module is green before the next begins. The core domain module
   has zero AI-framework dependencies; frameworks live in adapters.

## Stack baseline (this edition)

Java 21, Spring Boot 3.5.x, Spring AI 1.1.8 (ChatClient, advisors,
structured output, @Tool beans, MCP client wiring), LangGraph4j 1.9.9
StateGraph, LangChain4j 1.23.0 RAG (all-MiniLM-L6-v2 embeddings),
AWS SDK for Java v2 (Bedrock AgentCore adapter, inert without an ARN).
Provider switch by configuration: stub (default, offline) / Ollama /
Bedrock Converse — the decision path never depends on the provider.

This is the Spring AI + Spring Boot edition of the same spec implemented
by the Python edition (`../claimlens-python/`); behavior, rule file,
golden dataset, and safety suite are shared across editions.
