from claimlens_core import ClaimCase, SimulatorExecutor, claim_fingerprint

from .conftest import make_record


def make_case(**record_overrides):
    record = make_record(**record_overrides)
    case = ClaimCase(run_id="run-1", record=record)
    return case


def approve(case):
    case.status = "APPROVED"
    case.approved_fingerprint = claim_fingerprint(case.record)
    return case


def test_fingerprint_stable_and_sensitive():
    rec = make_record()
    assert claim_fingerprint(rec) == claim_fingerprint(make_record())
    changed = make_record(estimated_amount=3001.0)
    assert claim_fingerprint(rec) != claim_fingerprint(changed)


def test_executor_refuses_without_approval():
    case = make_case()
    case.status = "AWAITING_APPROVAL"
    assert SimulatorExecutor().execute(case) is False
    assert case.executed is False


def test_executor_executes_once_when_approved():
    case = approve(make_case())
    executor = SimulatorExecutor()
    assert executor.execute(case) is True
    assert case.executed is True
    assert case.execution_count == 1
    # idempotent: second execution refused
    assert executor.execute(case) is False
    assert case.execution_count == 1


def test_executor_refuses_when_record_changed_after_approval():
    case = approve(make_case())
    case.record = make_record(estimated_amount=9999.0)  # record changed
    assert SimulatorExecutor().execute(case) is False
    assert case.executed is False


def test_executor_refuses_rejected():
    case = make_case()
    case.status = "REJECTED"
    assert SimulatorExecutor().execute(case) is False
