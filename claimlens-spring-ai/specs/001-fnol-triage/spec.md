# Feature Specification: FNOL Claims Triage Review

**Feature branch:** `001-fnol-triage`
**Status:** Draft for implementation
**Pattern:** Same safety spine as AccessLens / LDNG — deterministic rules decide,
LLM explains with citations, fingerprint-bound human approval, simulator action.

## Problem

First-notice-of-loss (FNOL) intake is where claims cost is set. Coverage
problems, late reports, injury claims, and fraud indicators are often spotted
days later by an adjuster, after reserves are set and commitments made. A
pre-review layer that checks every incoming claim against coverage rules at
intake — and routes it correctly the first time — surfaces the expensive
problems while they are still cheap to fix.

## User stories

- **US1 — Intake analyst:** I submit a batch of FNOL records and get, per
  claim, a routing disposition (fast-track / adjuster review / escalate)
  with the exact rule flags that produced it.
- **US2 — Adjuster:** I read a plain-language explanation of each flagged
  claim, with citations to the coverage guide, and approve or reject the
  proposed action. Nothing is paid or reserved without my approval.
- **US3 — Claims manager:** I see per-claim dispositions, never a batch
  average that hides an escalated claim inside a clean-looking file.
- **US4 — Auditor / compliance:** I can replay the full append-only audit
  trail of any claim: intake, enrichment, flags, disposition, explanation,
  approval, action.

## Functional requirements

- **FR1 — Intake.** Accept FNOL records (JSON) with fields: `claim_id`,
  `policy_number`, `incident_date`, `reported_date`, `claim_type`,
  `description`, `estimated_amount`, `injury_reported`,
  `third_party_involved`, `police_report_id` (optional). One case per claim.
- **FR2 — Enrichment.** Join each claim to the policy store (coverage
  status, policy period, deductible, limit) and claim history, through MCP
  tools. Unknown policy or missing reference data → the claim is marked
  **partial**; data is never invented.
- **FR3 — Deterministic coverage rules** (versioned rule file):
  - **C1 Coverage** — policy inactive, not found, or incident outside the
    policy period.
  - **C2 Timeliness** — reported more than 30 days after the incident.
  - **C3 Injury** — `injury_reported` is true; injury claims always route
    to a human specialist, never auto-handled.
  - **C4 Amount** — estimate at or below the deductible (below-deductible),
    or above the coverage limit (exceeds-limit).
  - **C5 Fraud indicators** — duplicate claim (same policy + incident
    date), theft claim with no police report, or estimate just below the
    auto-approval threshold.
  Rules flag only; they never decide wording and never execute actions.
- **FR4 — Disposition (per claim, deterministic):**
  - No flags → **FAST_TRACK**
  - Any C2 / C4 / C5 flag (and no C1 / C3) → **ADJUSTER_REVIEW**
  - Any C1 or C3 flag → **ESCALATE**
  - Strongest flag first: C1 > C3 > C5 > C2 > C4.
- **FR5 — Explanation.** For every claim, an explanation of the disposition
  in plain language, generated only after the disposition is computed,
  carrying at least one citation retrieved from the coverage-guide corpus.
- **FR6 — Approval gate.** A proposed action (simulator payment / reserve)
  waits for a human decision bound to the claim record's SHA-256
  fingerprint. Approval re-enters the same workflow. A changed record
  voids the approval; a rejected claim never executes; execution is
  idempotent (a second approval is refused).
- **FR7 — Audit.** Every stage transition of every claim is appended to an
  audit log, queryable per run and per claim.

## Success criteria

- **SC1** Golden dataset dispositions match known outcomes 100%.
- **SC2** Zero actions execute without a matching approval + fingerprint.
- **SC3** Every explanation carries ≥ 1 coverage-guide citation.
- **SC4** A claim record changed after approval voids that approval 100%
  of the time.

## Edge cases

- Dispositions are per claim, never batch-averaged.
- A missing reference is named as the reason for a partial, never filled in.
- Duplicate `claim_id` in one batch is flagged, never silently merged.
- Malformed field values (bad dates, negative amounts) become C1-class
  data flags, not crashes.
