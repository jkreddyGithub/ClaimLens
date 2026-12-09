package com.claimlens.app;

import com.claimlens.agents.LangGraphTriageService;
import com.claimlens.agents.TriageDeps;
import com.claimlens.agents.TriageGraphFactory;
import com.claimlens.aws.AgentCoreRuntimeAdapter;
import com.claimlens.core.adapter.DataPack;
import com.claimlens.core.adapter.InMemoryAuditLog;
import com.claimlens.core.adapter.InMemoryCaseStore;
import com.claimlens.core.adapter.SimulatorExecutor;
import com.claimlens.core.adapter.UnavailableAgentRuntime;
import com.claimlens.core.engine.RuleEngine;
import com.claimlens.core.port.AgentRuntimePort;
import com.claimlens.core.port.AuditPort;
import com.claimlens.core.port.CaseStorePort;
import com.claimlens.core.port.ClaimHistoryPort;
import com.claimlens.core.port.ExplainerPort;
import com.claimlens.core.port.PolicyStorePort;
import com.claimlens.core.port.RagPort;
import com.claimlens.core.port.TriagePipeline;
import com.claimlens.rag.CoverageGuideRag;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * Wiring: every port gets exactly one adapter here. The explainer comes
 * from the Spring AI module's {@code ChatModelConfig} (provider-switched:
 * stub default / Ollama / Bedrock Converse). Swap a line in this class and
 * the pipeline runs on different infrastructure — the core and the graph
 * never change.
 */
@Configuration
public class AppConfig {

    @Bean
    PolicyStorePort policyStorePort() {
        return DataPack.policyStore();
    }

    @Bean
    ClaimHistoryPort claimHistoryPort() {
        return DataPack.claimHistory();
    }

    @Bean
    CaseStorePort caseStorePort() {
        return new InMemoryCaseStore();
    }

    @Bean
    AuditPort auditPort() {
        return new InMemoryAuditLog();
    }

    @Bean
    RuleEngine ruleEngine() {
        return new RuleEngine(DataPack.ruleConfig());
    }

    @Bean
    RagPort ragPort() {
        return new CoverageGuideRag();
    }

    @Bean
    AgentRuntimePort agentRuntimePort() {
        String arn = System.getenv("CLAIMLENS_AGENTCORE_ARN");
        if (arn != null && !arn.isBlank()) {
            return AgentCoreRuntimeAdapter.fromEnv();
        }
        return new UnavailableAgentRuntime();
    }

    @Bean
    TriageDeps triageDeps(CaseStorePort caseStore, AuditPort audit, RuleEngine engine,
                          PolicyStorePort policyStore, ClaimHistoryPort history, RagPort rag,
                          ExplainerPort explainer) {
        return new TriageDeps(caseStore, audit, engine, policyStore, history, rag,
                explainer, new SimulatorExecutor());
    }

    @Bean
    TriagePipeline triagePipeline(TriageDeps deps) throws Exception {
        return new LangGraphTriageService(new TriageGraphFactory(deps), deps);
    }
}
