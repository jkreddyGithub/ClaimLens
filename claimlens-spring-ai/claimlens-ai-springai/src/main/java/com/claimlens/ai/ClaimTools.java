package com.claimlens.ai;

import com.claimlens.core.domain.HistoryEntry;
import com.claimlens.core.domain.Passage;
import com.claimlens.core.domain.Policy;
import com.claimlens.core.port.ClaimHistoryPort;
import com.claimlens.core.port.PolicyStorePort;
import com.claimlens.core.port.RagPort;
import org.springframework.ai.tool.annotation.Tool;
import org.springframework.ai.tool.annotation.ToolParam;

import java.util.List;
import java.util.stream.Collectors;

/**
 * Spring AI tool-calling beans over the ClaimLens ports — the same
 * read-only tools the Python edition serves over MCP
 * ({@code policy_lookup}, {@code claim_history},
 * {@code coverage_guide_search}). They are registered on the ChatClient
 * when their backing ports are present, and are the tools an MCP server
 * would expose unchanged. Tools are read-only; the only mutating action
 * in the system is the gated simulator executor, which is never a tool.
 */
public final class ClaimTools {

    private static final int TOP_K = 3;

    private final PolicyStorePort policyStore;
    private final ClaimHistoryPort history;
    private final RagPort rag;

    public ClaimTools(PolicyStorePort policyStore, ClaimHistoryPort history, RagPort rag) {
        this.policyStore = policyStore;
        this.history = history;
        this.rag = rag;
    }

    @Tool(description = "Look up a policy by policy number: coverage status, policy period, "
            + "deductible and limit. Returns 'not found' when the policy is unknown.")
    public String policyLookup(@ToolParam(description = "The policy number, e.g. POL-1001") String policyNumber) {
        if (policyNumber == null || policyNumber.isBlank()) {
            return "No policy number was provided.";
        }
        Policy policy = policyStore == null ? null : policyStore.getPolicy(policyNumber.trim());
        if (policy == null) {
            return "Policy " + policyNumber + " not found in the policy store.";
        }
        return "Policy " + policy.policyNumber() + ": status " + policy.status()
                + ", period " + policy.periodStart() + ".." + policy.periodEnd()
                + ", deductible " + policy.deductible() + ", limit " + policy.limit()
                + ", holder " + policy.holderName() + ".";
    }

    @Tool(description = "List prior claims on a policy from the claim-history store, "
            + "used for duplicate-claim checks.")
    public String claimHistory(@ToolParam(description = "The policy number, e.g. POL-1001") String policyNumber) {
        if (policyNumber == null || policyNumber.isBlank() || history == null) {
            return "No claim history available.";
        }
        List<HistoryEntry> entries = history.historyFor(policyNumber.trim());
        if (entries.isEmpty()) {
            return "No prior claims for policy " + policyNumber + ".";
        }
        return entries.stream()
                .map(e -> e.claimId() + ": " + e.claimType() + " on " + e.incidentDate()
                        + " (" + e.status() + ")")
                .collect(Collectors.joining("; "));
    }

    @Tool(description = "Search the coverage guide for passages relevant to a question, "
            + "e.g. 'late reporting' or 'injury escalation'. Returns the matching guide "
            + "passages with their source ids — the only sources an explanation may cite.")
    public String coverageGuideSearch(@ToolParam(description = "What to search the coverage guide for") String query) {
        if (query == null || query.isBlank() || rag == null) {
            return "No search query was provided.";
        }
        List<Passage> passages = rag.retrieve(query.trim(), TOP_K);
        if (passages == null || passages.isEmpty()) {
            return "No matching coverage-guide passages were found.";
        }
        return passages.stream()
                .map(p -> "[" + p.sourceId() + "] " + p.text())
                .collect(Collectors.joining("\n"));
    }
}
