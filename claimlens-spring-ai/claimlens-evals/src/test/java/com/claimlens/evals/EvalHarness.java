package com.claimlens.evals;

import com.claimlens.agents.LangGraphTriageService;
import com.claimlens.agents.TriageDeps;
import com.claimlens.agents.TriageGraphFactory;
import com.claimlens.core.adapter.DataPack;
import com.claimlens.core.adapter.DeterministicExplainer;
import com.claimlens.core.adapter.InMemoryAuditLog;
import com.claimlens.core.adapter.InMemoryCaseStore;
import com.claimlens.core.adapter.SimulatorExecutor;
import com.claimlens.core.engine.RuleEngine;
import com.claimlens.core.port.ExplainerPort;
import com.claimlens.rag.CoverageGuideRag;

/**
 * Builds a fully wired triage service with local adapters — real graph,
 * real rules, real LangChain4j RAG over the coverage guide — for the eval
 * suites. Explainer is pluggable so the Spring AI path (and a hostile
 * model) can be evaluated through the identical pipeline.
 */
final class EvalHarness {

    private static CoverageGuideRag sharedRag;

    private EvalHarness() {
    }

    static synchronized CoverageGuideRag rag() {
        if (sharedRag == null) {
            sharedRag = new CoverageGuideRag();
        }
        return sharedRag;
    }

    static LangGraphTriageService newService(ExplainerPort explainer) throws Exception {
        TriageDeps deps = new TriageDeps(
                new InMemoryCaseStore(),
                new InMemoryAuditLog(),
                new RuleEngine(DataPack.ruleConfig()),
                DataPack.policyStore(),
                DataPack.claimHistory(),
                rag(),
                explainer,
                new SimulatorExecutor());
        return new LangGraphTriageService(new TriageGraphFactory(deps), deps);
    }

    static LangGraphTriageService newService() throws Exception {
        return newService(new DeterministicExplainer());
    }
}
