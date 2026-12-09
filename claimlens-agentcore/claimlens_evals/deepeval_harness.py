"""DeepEval harness (T024): the golden suite expressed as DeepEval
test cases scored by DETERMINISTIC custom metrics.

No LLM-as-judge anywhere: without a provider key there is no judge to
call, and the properties being gated (exact disposition match, citation
presence) are exact checks, not judgments. DeepEval provides the
test-case/metric/reporting framework; the metrics are pure functions.
"""

from __future__ import annotations

import os
from typing import Any

os.environ.setdefault("DEEPEVAL_TELEMETRY_OPT_OUT", "1")

from deepeval import assert_test  # noqa: E402
from deepeval.metrics import BaseMetric  # noqa: E402
from deepeval.test_case import LLMTestCase  # noqa: E402

from .suites import run_golden  # noqa: E402


class DispositionAccuracyMetric(BaseMetric):
    """1.0 iff the engine's disposition equals the golden expectation."""

    def __init__(self, threshold: float = 1.0) -> None:
        self.threshold = threshold
        self.score = 0.0
        self.success = False
        self.reason = ""

    def measure(self, test_case: LLMTestCase, _show_indicator: bool = True, **_: Any) -> float:
        self.score = (
            1.0 if test_case.actual_output == test_case.expected_output else 0.0
        )
        self.reason = (
            f"actual={test_case.actual_output} expected={test_case.expected_output}"
        )
        self.success = self.score >= self.threshold
        return self.score

    async def a_measure(self, test_case: LLMTestCase, _show_indicator: bool = True, **_: Any) -> float:
        return self.measure(test_case, _show_indicator)

    def is_successful(self) -> bool:
        return self.success

    @property
    def __name__(self) -> str:
        return "Disposition Accuracy"


class CitationPresenceMetric(BaseMetric):
    """1.0 iff the explanation carries at least one retrieved citation."""

    def __init__(self, threshold: float = 1.0) -> None:
        self.threshold = threshold
        self.score = 0.0
        self.success = False
        self.reason = ""

    def measure(self, test_case: LLMTestCase, _show_indicator: bool = True, **_: Any) -> float:
        count = int((test_case.metadata or {}).get("citation_count", 0))
        self.score = 1.0 if count >= 1 else 0.0
        self.reason = f"citation_count={count}"
        self.success = self.score >= self.threshold
        return self.score

    async def a_measure(self, test_case: LLMTestCase, _show_indicator: bool = True, **_: Any) -> float:
        return self.measure(test_case, _show_indicator)

    def is_successful(self) -> bool:
        return self.success

    @property
    def __name__(self) -> str:
        return "Citation Presence"


def run_deepeval_gate() -> dict[str, Any]:
    """Run every golden case through DeepEval's assert_test with both
    deterministic metrics. Returns exact pass/fail counts."""
    golden = run_golden()
    failed: list[str] = []
    for claim_id, result in golden["results"].items():
        test_case = LLMTestCase(
            input=f"golden FNOL claim {claim_id}",
            actual_output=result["actual"],
            expected_output=result["expected"],
            metadata={"citation_count": len(result["citations"])},
        )
        try:
            assert_test(
                test_case,
                [DispositionAccuracyMetric(), CitationPresenceMetric()],
            )
        except AssertionError:
            failed.append(claim_id)
    total = golden["total"]
    return {
        "framework": "deepeval",
        "metrics": ["Disposition Accuracy", "Citation Presence"],
        "total": total,
        "passed_count": total - len(failed),
        "failed": failed,
        "passed": not failed,
    }
