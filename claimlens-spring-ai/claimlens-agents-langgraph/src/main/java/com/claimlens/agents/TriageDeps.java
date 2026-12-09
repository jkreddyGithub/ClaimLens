package com.claimlens.agents;

import com.claimlens.core.engine.RuleEngine;
import com.claimlens.core.port.ActionExecutorPort;
import com.claimlens.core.port.AuditPort;
import com.claimlens.core.port.CaseStorePort;
import com.claimlens.core.port.ClaimHistoryPort;
import com.claimlens.core.port.ExplainerPort;
import com.claimlens.core.port.PolicyStorePort;
import com.claimlens.core.port.RagPort;

/** The ports and engine the graph nodes work against. */
public record TriageDeps(
        CaseStorePort caseStore,
        AuditPort audit,
        RuleEngine engine,
        PolicyStorePort policyStore,
        ClaimHistoryPort history,
        RagPort rag,
        ExplainerPort explainer,
        ActionExecutorPort executor) {
}
