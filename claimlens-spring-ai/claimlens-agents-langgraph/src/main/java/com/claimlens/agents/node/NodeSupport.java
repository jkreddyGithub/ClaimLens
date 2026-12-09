package com.claimlens.agents.node;

import com.claimlens.agents.TriageDeps;
import com.claimlens.core.domain.ClaimCase;
import com.claimlens.core.io.FnolParser;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;

/** Shared node plumbing: case lookup that fails loudly when a case is missing. */
abstract class NodeSupport {

    protected static final ObjectMapper MAPPER = new ObjectMapper();

    protected final TriageDeps deps;

    protected NodeSupport(TriageDeps deps) {
        this.deps = deps;
    }

    protected ClaimCase mustGet(String claimId) {
        ClaimCase c = deps.caseStore().get(claimId);
        if (c == null) {
            throw new IllegalStateException("claim " + claimId + " missing from case store");
        }
        return c;
    }

    protected static JsonNode readTree(String json) {
        try {
            return MAPPER.readTree(json == null || json.isBlank() ? "{}" : json);
        } catch (Exception e) {
            throw new IllegalArgumentException("Cannot parse batch payload JSON", e);
        }
    }
}
