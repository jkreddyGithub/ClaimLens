"""ClaimLens RAG adapter: coverage-guide retrieval with citations."""

from .pinecone_store import PineconeConfig, PineconeVectorStore
from .rag import (
    CoverageGuideRag,
    LexicalEmbeddings,
    build_vector_store,
    default_embeddings,
    load_corpus,
)

__all__ = [
    "CoverageGuideRag",
    "LexicalEmbeddings",
    "PineconeConfig",
    "PineconeVectorStore",
    "build_vector_store",
    "default_embeddings",
    "load_corpus",
]
