import pytest

from claimlens_rag import CoverageGuideRag


@pytest.fixture(scope="module")
def rag() -> CoverageGuideRag:
    return CoverageGuideRag()


def top_ids(rag: CoverageGuideRag, query: str, k: int = 3) -> list[str]:
    return [p.source_id for p in rag.retrieve(query, k=k)]


def test_corpus_has_six_documents(rag):
    passages = rag.retrieve("coverage", k=6)
    assert len({p.source_id for p in passages}) == 6


def test_injury_query_retrieves_injury_guide(rag):
    assert "injury" in top_ids(rag, "injury reported, needs a human injury specialist")


def test_timeliness_query_retrieves_timeliness_guide(rag):
    assert "timeliness" in top_ids(rag, "claim reported more than 30 days after the incident, late reporting")


def test_fraud_query_retrieves_fraud_guide(rag):
    assert "fraud" in top_ids(rag, "theft claim with no police report, duplicate claim, fraud indicators")


def test_amounts_query_retrieves_amounts_guide(rag):
    assert "amounts" in top_ids(rag, "estimate at or below the deductible, exceeds the policy limit")


def test_fasttrack_query_retrieves_fasttrack_guide(rag):
    assert "fasttrack" in top_ids(rag, "fast-track criteria: active policy, timely, no injury, no fraud indicators")


def test_passages_carry_source_ids_and_titles(rag):
    for passage in rag.retrieve("coverage basics", k=3):
        assert passage.source_id
        assert passage.title
        assert passage.text
