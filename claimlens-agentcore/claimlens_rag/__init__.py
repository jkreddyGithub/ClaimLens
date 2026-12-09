"""ClaimLens RAG adapter: coverage-guide retrieval with citations."""

from .rag import CoverageGuideRag, LexicalEmbeddings, default_embeddings, load_corpus

__all__ = ["CoverageGuideRag", "LexicalEmbeddings", "default_embeddings", "load_corpus"]
