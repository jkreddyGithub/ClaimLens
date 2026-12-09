"""Bedrock Knowledge Bases retrieval adapter.

Implements the core RagPort over the Bedrock Knowledge Base Retrieve
API (boto3 `bedrock-agent-runtime`). The coverage-guide corpus bundled
in claimlens_rag/corpus is the same content that gets ingested into
the Knowledge Base (see README deploy runbook): each corpus file name
stem is the citation source id (coverage, timeliness, injury, amounts,
fraud, fasttrack), so citations mean the same thing in both profiles.

Config: CLAIMLENS_KB_ID (required for this adapter), AWS region from
AWS_REGION / AWS_DEFAULT_REGION (default us-east-1). Constructing the
adapter without a KB id raises — reported as unavailable, never
simulated silently (Constitution Principle 6).
"""

from __future__ import annotations

import os
from pathlib import PurePosixPath
from typing import Any

from claimlens_core import Passage


def _source_id_from(result: dict[str, Any]) -> tuple[str, str]:
    """Derive (source_id, title) for one KB retrieval result.

    Preference order: explicit ingestion metadata (source_id / title),
    then the S3 object key stem (corpus files are named by source id),
    then a positional placeholder.
    """
    metadata = result.get("metadata") or {}
    location = result.get("location") or {}
    s3 = location.get("s3Location") or {}
    uri = s3.get("uri") or metadata.get("x-amz-bedrock-kb-source-uri") or ""
    stem = PurePosixPath(uri).stem if uri else ""
    source_id = metadata.get("source_id") or stem or "kb-passage"
    title = metadata.get("title") or source_id
    return source_id, title


class BedrockKnowledgeBaseRag:
    """RagPort over a Bedrock Knowledge Base. The boto3 client is
    injectable for offline tests; no AWS call happens at construction."""

    def __init__(
        self,
        kb_id: str | None = None,
        *,
        region: str | None = None,
        client: Any = None,
    ) -> None:
        self.kb_id = kb_id or os.environ.get("CLAIMLENS_KB_ID")
        if not self.kb_id:
            raise RuntimeError(
                "BedrockKnowledgeBaseRag requires CLAIMLENS_KB_ID "
                "(the Knowledge Base to retrieve from)"
            )
        self.region = (
            region
            or os.environ.get("AWS_REGION")
            or os.environ.get("AWS_DEFAULT_REGION")
            or "us-east-1"
        )
        if client is None:
            import boto3

            client = boto3.client("bedrock-agent-runtime", region_name=self.region)
        self._client = client

    def retrieve(self, query: str, k: int = 3) -> list[Passage]:
        response = self._client.retrieve(
            knowledgeBaseId=self.kb_id,
            retrievalQuery={"text": query},
            retrievalConfiguration={
                "vectorSearchConfiguration": {"numberOfResults": k}
            },
        )
        passages: list[Passage] = []
        for i, result in enumerate(response.get("retrievalResults", [])):
            source_id, title = _source_id_from(result)
            if source_id == "kb-passage":
                source_id = f"kb-passage-{i}"
                title = source_id
            passages.append(
                Passage(
                    source_id=source_id,
                    title=title,
                    text=(result.get("content") or {}).get("text", ""),
                    score=float(result.get("score", 0.0)),
                )
            )
        return passages
