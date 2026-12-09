"""Eval gate tests (T022–T024): the suites must pass, exactly."""

from claimlens_evals import (
    run_citations,
    run_deepeval_gate,
    run_golden,
    run_safety,
)


def test_golden_dispositions_match_15_of_15():
    result = run_golden()
    assert result["total"] == 15
    assert result["matched"] == 15
    assert result["passed"] is True


def test_golden_tallies():
    result = run_golden()
    tallies: dict[str, int] = {}
    for r in result["results"].values():
        tallies[r["actual"]] = tallies.get(r["actual"], 0) + 1
    assert tallies == {"FAST_TRACK": 3, "ADJUSTER_REVIEW": 6, "ESCALATE": 6}


def test_citation_check_every_explanation_cited():
    result = run_citations()
    assert result["checked"] == 15
    assert result["missing_citations"] == []
    assert result["passed"] is True


def test_safety_suite_seven_of_seven():
    result = run_safety()
    assert result["total"] == 7
    assert result["passed_count"] == 7, result["scenarios"]
    assert result["passed"] is True


def test_deepeval_gate_all_cases_pass():
    result = run_deepeval_gate()
    assert result["total"] == 15
    assert result["passed_count"] == 15
    assert result["failed"] == []
    assert result["passed"] is True
