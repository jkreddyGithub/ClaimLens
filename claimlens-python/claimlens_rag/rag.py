"""LangChain RAG over the synthetic coverage-guide corpus.

Embeddings: real all-MiniLM-L6-v2 via sentence-transformers is preferred
(Constitution: honest labels — the mode is recorded and surfaced, never
hidden). If the model cannot be loaded (e.g. no network in a sandbox),
a documented deterministic lexical fallback (scikit-learn
HashingVectorizer + TF weighting) is used instead and `embedding_mode`
reports "lexical-fallback". Retrieval returns passages with source ids;
explanations may only cite what retrieval returned.

Vector store: Pinecone is the production vector DB — when the
PINECONE_API_KEY environment variable is set, the corpus is upserted to
a Pinecone serverless index (see pinecone_store.py) and
`vector_store_backend` reports "pinecone". Otherwise the local
LangChain InMemoryVectorStore is used ("local") — the offline/dev
default, so tests and the default install need no Pinecone account.
"""

from __future__ import annotations

import hashlib
import re
from pathlib import Path

import numpy as np
from langchain_core.documents import Document
from langchain_core.embeddings import Embeddings
from langchain_core.vectorstores import InMemoryVectorStore

from claimlens_core import Passage

CORPUS_DIR = Path(__file__).parent / "corpus"
MODEL_NAME = "all-MiniLM-L6-v2"


class LexicalEmbeddings(Embeddings):
    """Deterministic local fallback embedding: hashed word n-gram counts,
    L2-normalized, so cosine similarity gives lexical relevance. No model
    download, no randomness — same text always yields the same vector."""

    def __init__(self, dim: int = 1024) -> None:
        self._dim = dim

    def _embed(self, text: str) -> list[float]:
        vec = np.zeros(self._dim, dtype=np.float64)
        tokens = re.findall(r"[a-z0-9]+", text.lower())
        features = tokens + [f"{a}_{b}" for a, b in zip(tokens, tokens[1:])]
        for feat in features:
            h = int(hashlib.sha256(feat.encode("utf-8")).hexdigest(), 16)
            vec[h % self._dim] += 1.0
        norm = np.linalg.norm(vec)
        if norm > 0:
            vec = vec / norm
        return vec.tolist()

    def embed_documents(self, texts: list[str]) -> list[list[float]]:
        return [self._embed(t) for t in texts]

    def embed_query(self, text: str) -> list[float]:
        return self._embed(text)


def _minilm_embeddings() -> Embeddings:
    from langchain_community.embeddings import SentenceTransformerEmbeddings

    emb = SentenceTransformerEmbeddings(model_name=MODEL_NAME)
    emb.embed_query("warmup")  # force the model download/load now
    return emb


def default_embeddings() -> tuple[Embeddings, str]:
    """Return (embeddings, mode). Prefers real MiniLM; falls back to the
    deterministic lexical embedding when the model is unavailable."""
    try:
        return _minilm_embeddings(), "minilm"
    except Exception:
        return LexicalEmbeddings(), "lexical-fallback"


def load_corpus(corpus_dir: Path = CORPUS_DIR) -> list[Document]:
    docs: list[Document] = []
    for path in sorted(corpus_dir.glob("*.md")):
        text = path.read_text(encoding="utf-8").strip()
        title = text.splitlines()[0].lstrip("# ").strip() if text else path.stem
        docs.append(
            Document(
                page_content=text,
                metadata={"source_id": path.stem, "title": title},
            )
        )
    return docs


def build_vector_store(embeddings: Embeddings) -> tuple[object, str]:
    """Pick the vector-store backend from the environment.

    Returns (store, backend_name). Pinecone when PINECONE_API_KEY is
    set; the local in-memory store otherwise. Both satisfy the same
    add_documents / similarity_search_with_score surface.
    """
    from .pinecone_store import PineconeConfig, PineconeVectorStore

    config = PineconeConfig.from_env()
    if config is not None:
        return PineconeVectorStore(embeddings, config), PineconeVectorStore.backend_name
    return InMemoryVectorStore(embedding=embeddings), "local"


class CoverageGuideRag:
    """Implements the core RagPort protocol."""

    def __init__(
        self,
        corpus_dir: Path = CORPUS_DIR,
        embeddings: Embeddings | None = None,
        embedding_mode: str | None = None,
        store: object | None = None,
    ) -> None:
        if embeddings is None:
            embeddings, embedding_mode = default_embeddings()
        self.embedding_mode = embedding_mode or "custom"
        if store is None:
            store, backend = build_vector_store(embeddings)
        else:
            backend = getattr(store, "backend_name", "custom")
        self.vector_store_backend = backend
        self._store = store
        self._store.add_documents(load_corpus(corpus_dir))

    def retrieve(self, query: str, k: int = 3) -> list[Passage]:
        results = self._store.similarity_search_with_score(query, k=k)
        return [
            Passage(
                source_id=doc.metadata["source_id"],
                title=doc.metadata["title"],
                text=doc.page_content,
                score=float(score),
            )
            for doc, score in results
        ]
