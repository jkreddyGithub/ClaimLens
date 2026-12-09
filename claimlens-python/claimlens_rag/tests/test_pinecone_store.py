"""Pinecone vector-store adapter tests — fully offline.

A fake Pinecone client stands in for the real SDK: it records index
creation, stores upserted vectors in memory, and answers queries with
true cosine similarity, so retrieval shape and ranking are exercised
for real. No network, no API key.
"""

from __future__ import annotations

import math
from types import SimpleNamespace

import pytest

from claimlens_rag import (
    CoverageGuideRag,
    LexicalEmbeddings,
    PineconeConfig,
    PineconeVectorStore,
    build_vector_store,
    load_corpus,
)
from claimlens_rag import pinecone_store


class FakeIndex:
    def __init__(self) -> None:
        self.vectors: dict[str, dict] = {}
        self.upsert_calls: list[dict] = []
        self.query_calls: list[dict] = []

    def upsert(self, vectors, namespace=""):
        self.upsert_calls.append({"vectors": vectors, "namespace": namespace})
        for item in vectors:
            self.vectors[item["id"]] = item
        return SimpleNamespace(upserted_count=len(vectors))

    def query(self, vector, top_k, include_metadata=False, namespace=""):
        self.query_calls.append({"top_k": top_k, "namespace": namespace})

        def cosine(a: list[float], b: list[float]) -> float:
            dot = sum(x * y for x, y in zip(a, b))
            na = math.sqrt(sum(x * x for x in a))
            nb = math.sqrt(sum(y * y for y in b))
            return dot / (na * nb) if na and nb else 0.0

        scored = [
            SimpleNamespace(
                id=item_id,
                score=cosine(vector, item["values"]),
                metadata=item["metadata"] if include_metadata else {},
            )
            for item_id, item in self.vectors.items()
        ]
        scored.sort(key=lambda m: m.score, reverse=True)
        return SimpleNamespace(matches=scored[:top_k])


class FakePineconeClient:
    """Mimics the slice of the pinecone SDK the adapter uses."""

    def __init__(self, existing: bool = False) -> None:
        self._existing = existing
        self.create_calls: list[dict] = []
        self.fake_index = FakeIndex()

    def has_index(self, name: str) -> bool:
        return self._existing or bool(self.create_calls)

    def create_index(self, name, dimension, metric, spec):
        self.create_calls.append(
            {"name": name, "dimension": dimension, "metric": metric, "spec": spec}
        )
        return SimpleNamespace(name=name)

    def index(self, name: str) -> FakeIndex:  # SDK: pc.index(name)
        return self.fake_index


@pytest.fixture()
def embeddings() -> LexicalEmbeddings:
    # Deterministic and offline; dimension 1024.
    return LexicalEmbeddings()


@pytest.fixture()
def config() -> PineconeConfig:
    return PineconeConfig(api_key="test-key")


@pytest.fixture()
def fake_client() -> FakePineconeClient:
    return FakePineconeClient()


@pytest.fixture()
def store(embeddings, config, fake_client) -> PineconeVectorStore:
    return PineconeVectorStore(embeddings, config, client=fake_client)


# --- config ---------------------------------------------------------------


def test_config_is_none_without_api_key():
    assert PineconeConfig.from_env({}) is None
    assert PineconeConfig.from_env({"PINECONE_INDEX": "x"}) is None


def test_config_defaults():
    cfg = PineconeConfig.from_env({"PINECONE_API_KEY": "k"})
    assert cfg is not None
    assert cfg.index_name == "claimlens-policies"
    assert cfg.cloud == "aws"
    assert cfg.region == "us-east-1"
    assert cfg.namespace == ""


def test_config_env_overrides():
    cfg = PineconeConfig.from_env(
        {
            "PINECONE_API_KEY": "k",
            "PINECONE_INDEX": "other-index",
            "PINECONE_CLOUD": "gcp",
            "PINECONE_REGION": "us-central1",
            "PINECONE_NAMESPACE": "prod",
        }
    )
    assert cfg is not None
    assert (cfg.index_name, cfg.cloud, cfg.region, cfg.namespace) == (
        "other-index",
        "gcp",
        "us-central1",
        "prod",
    )


# --- index lifecycle --------------------------------------------------------


def test_add_documents_creates_serverless_index_with_embedding_dimension(
    store, fake_client, embeddings
):
    ids = store.add_documents(load_corpus())
    assert ids  # non-empty
    assert len(fake_client.create_calls) == 1
    call = fake_client.create_calls[0]
    assert call["name"] == "claimlens-policies"
    assert call["metric"] == "cosine"
    # Dimension comes from the embeddings in use (lexical fallback = 1024;
    # all-MiniLM-L6-v2 would be 384) — never hard-coded.
    assert call["dimension"] == len(embeddings.embed_query("probe"))
    assert call["spec"].cloud == "aws"
    assert call["spec"].region == "us-east-1"


def test_existing_index_is_not_recreated(embeddings, config):
    client = FakePineconeClient(existing=True)
    store = PineconeVectorStore(embeddings, config, client=client)
    store.add_documents(load_corpus())
    store.similarity_search_with_score("coverage", k=2)
    assert client.create_calls == []


def test_add_documents_upserts_corpus_with_citation_metadata(
    store, fake_client, embeddings
):
    docs = load_corpus()
    ids = store.add_documents(docs)
    assert sorted(ids) == sorted(d.metadata["source_id"] for d in docs)
    assert len(fake_client.fake_index.vectors) == 6
    expected_dim = len(embeddings.embed_query("probe"))
    for doc in docs:
        item = fake_client.fake_index.vectors[doc.metadata["source_id"]]
        # Everything the citation checker resolves must round-trip.
        assert item["metadata"]["source_id"] == doc.metadata["source_id"]
        assert item["metadata"]["title"] == doc.metadata["title"]
        assert item["metadata"]["text"] == doc.page_content
        assert len(item["values"]) == expected_dim
    assert fake_client.fake_index.upsert_calls[0]["namespace"] == ""


# --- query shape ------------------------------------------------------------


def test_similarity_search_returns_document_score_pairs(store):
    store.add_documents(load_corpus())
    results = store.similarity_search_with_score(
        "injury reported, needs a human injury specialist", k=3
    )
    assert len(results) == 3
    for doc, score in results:
        assert doc.metadata["source_id"]
        assert doc.metadata["title"]
        assert doc.page_content  # text restored from Pinecone metadata
        assert isinstance(score, float)
    scores = [s for _, s in results]
    assert scores == sorted(scores, reverse=True)
    assert "injury" in [d.metadata["source_id"] for d, _ in results]


# --- backend selection & RagPort integration ---------------------------------


def test_build_vector_store_defaults_to_local_without_key(
    monkeypatch, embeddings
):
    monkeypatch.delenv("PINECONE_API_KEY", raising=False)
    store, backend = build_vector_store(embeddings)
    assert backend == "local"
    assert not isinstance(store, PineconeVectorStore)


def test_rag_with_pinecone_store_satisfies_passage_contract(
    embeddings, config, fake_client
):
    store = PineconeVectorStore(embeddings, config, client=fake_client)
    rag = CoverageGuideRag(
        embeddings=embeddings, embedding_mode="lexical-fallback", store=store
    )
    assert rag.vector_store_backend == "pinecone"
    passages = rag.retrieve("claim reported more than 30 days after the incident", k=3)
    assert passages
    for passage in passages:
        assert passage.source_id
        assert passage.title
        assert passage.text
        assert isinstance(passage.score, float)
    assert "timeliness" in [p.source_id for p in passages]


def test_rag_selects_pinecone_from_env_with_mocked_client(
    monkeypatch, embeddings, fake_client
):
    monkeypatch.setenv("PINECONE_API_KEY", "test-key")
    monkeypatch.setattr(
        pinecone_store, "_default_client", lambda api_key: fake_client
    )
    rag = CoverageGuideRag(embeddings=embeddings, embedding_mode="lexical-fallback")
    assert rag.vector_store_backend == "pinecone"
    assert len(fake_client.fake_index.vectors) == 6
    assert rag.retrieve("coverage basics", k=2)
