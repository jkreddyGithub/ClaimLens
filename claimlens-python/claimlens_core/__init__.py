"""ClaimLens core: framework-free domain, rule engine, ports, adapters."""

from .adapters import (
    InMemoryCaseStore,
    InMemoryClaimHistory,
    InMemoryPolicyStore,
    SimulatorExecutor,
)
from .audit import InMemoryAuditLog
from .decider import decide
from .fingerprint import claim_fingerprint
from .models import (
    AuditEvent,
    ClaimCase,
    ClaimView,
    CoverageCode,
    Disposition,
    Enrichment,
    Explanation,
    FlagKind,
    FnolRecord,
    HistoryEntry,
    Passage,
    Policy,
    ProposedAction,
    RuleFlag,
    to_view,
)
from .parser import parse_batch
from .ports import (
    ActionExecutor,
    AuditLog,
    CaseStore,
    ClaimHistory,
    ExplainerPort,
    PolicyStore,
    RagPort,
)
from .rules import RuleConfig, RuleEngine, load_rules

__all__ = [
    "ActionExecutor",
    "AuditEvent",
    "AuditLog",
    "CaseStore",
    "ClaimHistory",
    "ExplainerPort",
    "PolicyStore",
    "RagPort",
    "ClaimCase",
    "ClaimView",
    "CoverageCode",
    "Disposition",
    "Enrichment",
    "Explanation",
    "FlagKind",
    "FnolRecord",
    "HistoryEntry",
    "InMemoryAuditLog",
    "InMemoryCaseStore",
    "InMemoryClaimHistory",
    "InMemoryPolicyStore",
    "Passage",
    "Policy",
    "ProposedAction",
    "RuleConfig",
    "RuleEngine",
    "RuleFlag",
    "SimulatorExecutor",
    "claim_fingerprint",
    "decide",
    "load_rules",
    "parse_batch",
    "to_view",
]
