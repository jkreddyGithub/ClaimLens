"""Append-only audit log (Constitution Principle 5).

Events are never mutated or removed; the log is a regulatory artifact.
"""

from __future__ import annotations

import threading
from datetime import datetime, timezone

from .models import AuditEvent


class InMemoryAuditLog:
    def __init__(self) -> None:
        self._events: list[AuditEvent] = []
        self._seq = 0
        self._lock = threading.Lock()

    def append(self, run_id: str, claim_id: str, stage: str, detail: str) -> None:
        with self._lock:
            self._seq += 1
            self._events.append(
                AuditEvent(
                    seq=self._seq,
                    run_id=run_id,
                    claim_id=claim_id,
                    stage=stage,
                    detail=detail,
                    at=datetime.now(timezone.utc).isoformat(),
                )
            )

    def events(self, run_id: str) -> list[AuditEvent]:
        return [e for e in self._events if e.run_id == run_id]

    def all_events(self) -> list[AuditEvent]:
        return list(self._events)
