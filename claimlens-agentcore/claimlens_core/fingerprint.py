"""SHA-256 fingerprinting of claim records (Constitution Principle 2).

The fingerprint covers the canonical submitted claim fields. data_issues
are derived during parsing, so they are excluded — the fingerprint binds
the human approval to the claim data itself.
"""

from __future__ import annotations

import hashlib
import json

from .models import FnolRecord


def claim_fingerprint(record: FnolRecord) -> str:
    payload = record.model_dump(mode="json", exclude={"data_issues"})
    canonical = json.dumps(payload, sort_keys=True, separators=(",", ":"))
    return hashlib.sha256(canonical.encode("utf-8")).hexdigest()
