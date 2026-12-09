"""Eval gate CLI: python -m claimlens_evals

Runs the golden suite, citation check, safety suite, and the DeepEval
harness. Exit code 0 only when every suite passes.
"""

from __future__ import annotations

import json
import sys

from .deepeval_harness import run_deepeval_gate
from .suites import run_all


def main() -> int:
    report = run_all()
    deepeval = run_deepeval_gate()
    report["deepeval"] = {
        "passed_count": deepeval["passed_count"],
        "total": deepeval["total"],
        "passed": deepeval["passed"],
    }
    report["passed"] = report["passed"] and deepeval["passed"]
    print(json.dumps(report, indent=2))
    return 0 if report["passed"] else 1


if __name__ == "__main__":
    sys.exit(main())
