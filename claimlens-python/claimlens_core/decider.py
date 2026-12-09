"""Disposition decider — pure, deterministic, per claim (never a batch
average; Constitution Principle 1, Plan decision 1).

  no flags                  -> FAST_TRACK
  any C1 or C3 flag         -> ESCALATE
  any C2 / C4 / C5 flag     -> ADJUSTER_REVIEW
"""

from __future__ import annotations

from .models import CoverageCode, Disposition, RuleFlag


def decide(flags: list[RuleFlag]) -> Disposition:
    codes = {f.code for f in flags}
    if not codes:
        return Disposition.FAST_TRACK
    if codes & {CoverageCode.C1, CoverageCode.C3}:
        return Disposition.ESCALATE
    return Disposition.ADJUSTER_REVIEW
