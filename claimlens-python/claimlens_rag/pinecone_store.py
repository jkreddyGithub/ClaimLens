"""Pinecone-backed vector store for the coverage-guide corpus.

This is the production vector-DB path for the RAG layer. It sits behind
exactly the same two-method surface that `CoverageGuideRag` uses from
LangChain's `InMemoryVectorStore` — `add_documents` and
`similarity_search_with_score` — so swapping backends changes nothing
downstream: `retrieve()` still returns `Passage` objects whose
`source_id` / `title` / `text` the citation checker resolves identically.

Selection is by environment (see `PineconeConfig.from_env` and
`build_vector_store` in rag.py): when `PINECONE_API_KEY` is set the RAG
layer uses Pinecone; otherwise it uses the local in-memory store, so the
offline test suite and the default install are untouched. The official
`pinecone` SDK is an optional dependency (`pip install -e ".[pinecone]"`)
and is imported lazily — this module imports cleanly without it.

Honest label: the Pinecone path is unit-tested against a mocked Pinecone
client (claimlens_rag/tests/test_pinecone_store.py). Live verification
against a real Pinecone index is pending an API key.
"""

from __future__ import annotations

import os
from dataclasses import dataclass
from typing import Any, Mapping

from langchain_core.documents import Document
from langchain_core.embeddings import Embeddings

DEFAULT_INDEX_NAME = "claimlens-policies"
DEFAULT_CLOUD = "aws"
DEFAULT_REGION = "us-east-1"
METRIC = "cosine"


@dataclass(frozen=True)
class PineconeConfig:
    """Pinecone connection settings, built from the environment.

    PINECONE_API_KEY   required to enable the Pinecone backend at all
    PINECONE_INDEX     index name (default "claimlens-policies")
    PINECONE_CLOUD     serverless cloud (default "aws")
    PINECONE_REGION    serverless region (default "us-east-1")
    PINECONE_NAMESPACE index namespace (default "" — the default namespace)
    """

    api_key: str
    index_name: str = DEFAULT_INDEX_NAME
    cloud: str = DEFAULT_CLOUD
    region: str = DEFAULT_REGION
    namespace: str = ""

    @classmethod
    def from_env(cls, env: Mapping[str, str] | None = None) -> PineconeConfig | None:
        """Return a config when PINECONE_API_KEY is set, else None —
        None is the signal to stay on the local store."""
        env = os.environ if env is None else env
        api_key = env.get("PINECONE_API_KEY")
        if not api_key:
            return None
        return cls(
            api_key=api_key,
            index_name=env.get("PINECONE_INDEX", DEFAULT_INDEX_NAME),
            cloud=env.get("PINECONE_CLOUD", DEFAULT_CLOUD),
            region=env.get("PINECONE_REGION", DEFAULT_REGION),
            namespace=env.get("PINECONE_NAMESPACE", ""),
        )


def _default_client(api_key: str) -> Any:
    """Build the real Pinecone client. Imported lazily so the optional
    SDK is only required when the Pinecone backend is actually selected.
    Tests patch this factory (or pass a client) to stay offline."""
    from pinecone import Pinecone

    return Pinecone(api_key=api_key)


def _field(obj: Any, name: str) -> Any:
    """Read a field from an SDK response object or a plain mapping —
    the Pinecone SDK returns objects, test doubles may use either."""
    if isinstance(obj, Mapping):
        return obj.get(name)
    return getattr(obj, name, None)


class PineconeVectorStore:
    """Vector-store adapter over the official Pinecone SDK.

    Mirrors the slice of LangChain's InMemoryVectorStore API that
    CoverageGuideRag consumes. The index is created (serverless,
    cosine) on first use if it does not exist, with the dimension taken
    from the embeddings actually in use — 384 for all-MiniLM-L6-v2,
    1024 for the lexical fallback — never a hard-coded guess.
    """

    backend_name = "pinecone"

    def __init__(
        self,
        embedding: Embeddings,
        config: PineconeConfig,
        client: Any | None = None,
    ) -> None:
        self._embedding = embedding
        self._config = config
        self._client = client if client is not None else _default_client(config.api_key)
        self._index: Any | None = None

    def _ensure_index(self, dimension: int) -> Any:
        if self._index is not None:
            return self._index
        cfg = self._config
        if not self._client.has_index(cfg.index_name):
            from pinecone import ServerlessSpec

            self._client.create_index(
                name=cfg.index_name,
                dimension=dimension,
                metric=METRIC,
                spec=ServerlessSpec(cloud=cfg.cloud, region=cfg.region),
            )
        self._index = self._client.index(cfg.index_name)
        return self._index

    def add_documents(self, documents: list[Document]) -> list[str]:
        """Embed and upsert documents. Each document is stored under its
        source_id with source_id/title/text in metadata, so a query hit
        carries everything the citation checker needs."""
        if not documents:
            return []
        vectors = self._embedding.embed_documents([d.page_content for d in documents])
        index = self._ensure_index(len(vectors[0]))
        payload = [
            {
                "id": doc.metadata["source_id"],
                "values": values,
                "metadata": {
                    "source_id": doc.metadata["source_id"],
                    "title": doc.metadata["title"],
                    "text": doc.page_content,
                },
            }
            for doc, values in zip(documents, vectors)
        ]
        index.upsert(vectors=payload, namespace=self._config.namespace)
        return [item["id"] for item in payload]

    def similarity_search_with_score(
        self, query: str, k: int = 3
    ) -> list[tuple[Document, float]]:
        """Cosine-similarity search; returns (Document, score) pairs in
        the same shape as InMemoryVectorStore — highest score first,
        page_content and source_id/title metadata restored from the
        Pinecone metadata stored at upsert time."""
        vector = self._embedding.embed_query(query)
        index = self._ensure_index(len(vector))
        response = index.query(
            vector=vector,
            top_k=k,
            include_metadata=True,
            namespace=self._config.namespace,
        )
        matches = _field(response, "matches") or []
        results: list[tuple[Document, float]] = []
        for match in matches:
            metadata = _field(match, "metadata") or {}
            results.append(
                (
                    Document(
                        page_content=metadata.get("text", ""),
                        metadata={
                            "source_id": metadata.get("source_id", ""),
                            "title": metadata.get("title", ""),
                        },
                    ),
                    float(_field(match, "score")),
                )
            )
        return results
