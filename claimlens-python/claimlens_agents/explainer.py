"""Explainer adapters (T017).

The disposition is computed by the deterministic engine BEFORE any of
this runs. Explainers receive the record, the flags, and the retrieved
coverage-guide passages, and return an Explanation — a type with no
disposition field, so a model cannot decide (Principle 1). Citations in
the output are restricted to passages actually retrieved for the claim
(Plan decision 4: citations are retrieved, not remembered).

Provider switch (CLAIMLENS_PROVIDER): stub (default, offline) /
openai / anthropic / bedrock. A provider whose LangChain partner
package or API key is missing raises an informative error — reported
as unavailable, never simulated silently (Principle 6).
"""

from __future__ import annotations

import os
from typing import Any

from claimlens_core import Explanation, FnolRecord, Passage, RuleFlag


class StubExplainer:
    """Deterministic offline explainer: composes the explanation from
    the flags and the retrieved passages. Same input -> same output."""

    def explain(
        self,
        *,
        record: FnolRecord,
        flags: list[RuleFlag],
        passages: list[Passage],
    ) -> Explanation:
        citations = tuple(p.source_id for p in passages)
        if not flags:
            body = (
                "No coverage flags were raised: the policy is active, the "
                "incident is inside the policy period, the claim was "
                "reported on time, no injury is reported, the estimate is "
                "above the deductible and within the limit, and no fraud "
                "indicators are present."
            )
        else:
            parts = "; ".join(f"{f.code} {f.kind.value} — {f.detail}" for f in flags)
            body = f"Flags raised: {parts}."
        guide = ""
        if passages:
            guide = (
                f" Per the coverage guide [{passages[0].source_id}] "
                f"({passages[0].title}): this routing follows the guide's "
                "handling for this situation."
            )
        text = (
            f"Claim {record.claim_id} ({record.claim_type}) on policy "
            f"{record.policy_number}: {body}{guide}"
        )
        return Explanation(text=text, citations=citations)


class LangChainExplainer:
    """Explainer over any LangChain chat model. The prompt contains the
    flags and the retrieved passages only; the model's cited source ids
    are filtered to the retrieved set."""

    def __init__(self, model: Any) -> None:
        self._model = model

    def explain(
        self,
        *,
        record: FnolRecord,
        flags: list[RuleFlag],
        passages: list[Passage],
    ) -> Explanation:
        allowed = [p.source_id for p in passages]
        flag_text = (
            "; ".join(f"{f.code} {f.kind.value}: {f.detail}" for f in flags)
            or "no flags"
        )
        passage_text = "\n\n".join(
            f"[{p.source_id}] {p.title}\n{p.text}" for p in passages
        )
        prompt = (
            "Explain, in plain language for an adjuster, why this insurance "
            "claim was routed the way it was. The routing decision has "
            "already been made by a deterministic rule engine — do not "
            "change it or recommend a different one. Use only the passages "
            "below and cite them by source id, e.g. [injury].\n\n"
            f"Claim: {record.claim_id}, type {record.claim_type}, "
            f"policy {record.policy_number}.\n"
            f"Rule flags: {flag_text}\n\n"
            f"Coverage guide passages:\n{passage_text}\n\n"
            "End your explanation with a line 'CITATIONS: ' followed by "
            "the comma-separated source ids you used."
        )
        response = self._model.invoke(prompt)
        text = getattr(response, "content", str(response)).strip()
        cited: list[str] = []
        for line in text.splitlines():
            if line.startswith("CITATIONS:"):
                cited = [
                    token.strip().strip("[]")
                    for token in line.split(":", 1)[1].split(",")
                    if token.strip()
                ]
        citations = tuple(s for s in cited if s in allowed) or tuple(allowed[:1])
        return Explanation(text=text, citations=citations)


def build_explainer(provider: str | None = None) -> Any:
    """Provider factory. Default: stub (fully offline, deterministic)."""
    name = (provider or os.environ.get("CLAIMLENS_PROVIDER", "stub")).lower()
    if name == "stub":
        return StubExplainer()
    if name == "openai":
        try:
            from langchain_openai import ChatOpenAI
        except ImportError as exc:
            raise RuntimeError(
                "provider 'openai' requires the langchain-openai package "
                "(pip install langchain-openai) and OPENAI_API_KEY"
            ) from exc
        if not os.environ.get("OPENAI_API_KEY"):
            raise RuntimeError("provider 'openai' requires OPENAI_API_KEY")
        return LangChainExplainer(ChatOpenAI(model="gpt-4o-mini", temperature=0))
    if name == "anthropic":
        try:
            from langchain_anthropic import ChatAnthropic
        except ImportError as exc:
            raise RuntimeError(
                "provider 'anthropic' requires the langchain-anthropic "
                "package (pip install langchain-anthropic) and "
                "ANTHROPIC_API_KEY"
            ) from exc
        if not os.environ.get("ANTHROPIC_API_KEY"):
            raise RuntimeError("provider 'anthropic' requires ANTHROPIC_API_KEY")
        return LangChainExplainer(
            ChatAnthropic(model="claude-sonnet-4-5", temperature=0)
        )
    if name == "bedrock":
        try:
            from langchain_aws import ChatBedrock
        except ImportError as exc:
            raise RuntimeError(
                "provider 'bedrock' requires the langchain-aws package "
                "(pip install langchain-aws) and AWS credentials"
            ) from exc
        return LangChainExplainer(
            ChatBedrock(
                model_id="anthropic.claude-sonnet-4-5", temperature=0
            )
        )
    raise RuntimeError(f"unknown CLAIMLENS_PROVIDER: {name!r}")
