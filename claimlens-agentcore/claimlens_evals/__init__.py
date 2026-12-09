"""ClaimLens evals: golden + safety + citation suites and the
DeepEval gate. Evals are a build gate, not a report (Principle 7)."""

from .deepeval_harness import run_deepeval_gate
from .suites import (
    build_local_service,
    run_all,
    run_citations,
    run_golden,
    run_safety,
    run_smoke,
)

__all__ = [
    "build_local_service",
    "run_all",
    "run_citations",
    "run_deepeval_gate",
    "run_golden",
    "run_safety",
    "run_smoke",
]
