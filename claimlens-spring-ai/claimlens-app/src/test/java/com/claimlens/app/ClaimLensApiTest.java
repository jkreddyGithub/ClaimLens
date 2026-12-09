package com.claimlens.app;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * End-to-end API test against the fully wired application (stub provider,
 * real graph, real RAG) through the Spring MVC stack. MockMvc is used
 * because JVM loopback TCP is blocked in the build sandbox; the same
 * sequence is additionally verified over real HTTP with curl against the
 * booted jar (see README "Live smoke").
 */
@SpringBootTest
@AutoConfigureMockMvc
class ClaimLensApiTest {

    @Autowired
    private MockMvc mvc;

    private final ObjectMapper mapper = new ObjectMapper();

    private JsonNode json(MvcResult result) throws Exception {
        return mapper.readTree(result.getResponse().getContentAsString());
    }

    @Test
    void sampleRunApproveRejectAndAuditFlow() throws Exception {
        MvcResult started = mvc.perform(post("/api/runs/sample"))
                .andExpect(status().isCreated()).andReturn();
        JsonNode startBody = json(started);
        String runId = startBody.get("run_id").asText();
        JsonNode tallies = startBody.get("tallies");
        assertEquals(1, tallies.get("FAST_TRACK").asInt());
        assertEquals(3, tallies.get("ADJUSTER_REVIEW").asInt());
        assertEquals(1, tallies.get("ESCALATE").asInt());
        assertEquals(4, tallies.get("flagged").asInt());
        assertEquals(1, tallies.get("partial").asInt());

        // approve executes once
        MvcResult approved = mvc.perform(post("/api/claims/CLM-S9/approve"))
                .andExpect(status().isOk()).andReturn();
        assertEquals("EXECUTED", json(approved).get("status").asText());

        // second approve is refused with 409
        mvc.perform(post("/api/claims/CLM-S9/approve"))
                .andExpect(status().isConflict());

        // reject never executes
        mvc.perform(post("/api/claims/CLM-S5/reject"))
                .andExpect(status().isOk());
        MvcResult claimResult = mvc.perform(get("/api/claims/CLM-S5"))
                .andExpect(status().isOk()).andReturn();
        JsonNode claim = json(claimResult);
        assertEquals("REJECTED", claim.get("status").asText());
        assertEquals(false, claim.get("executed").asBoolean());

        // audit: 25 run events + 2 approval + 2 rejection
        MvcResult auditResult = mvc.perform(get("/api/audit/" + runId))
                .andExpect(status().isOk()).andReturn();
        assertEquals(29, json(auditResult).get("events").size());

        // graph + smoke eval + health
        MvcResult mermaid = mvc.perform(get("/api/graph/mermaid"))
                .andExpect(status().isOk()).andReturn();
        assertTrue(mermaid.getResponse().getContentAsString().contains("intake"));
        MvcResult smoke = mvc.perform(get("/api/evals/smoke"))
                .andExpect(status().isOk()).andReturn();
        assertEquals("15/15", json(smoke).get("golden").asText());
        assertEquals(true, json(smoke).get("passed").asBoolean());
        MvcResult health = mvc.perform(get("/health"))
                .andExpect(status().isOk()).andReturn();
        assertEquals("ok", json(health).get("status").asText());
        assertEquals("stub", json(health).get("provider").asText());
        assertEquals(false, json(health).get("agentcore_available").asBoolean());
    }

    @Test
    void unknownClaimAndRunReturn404() throws Exception {
        mvc.perform(get("/api/claims/CLM-NOPE")).andExpect(status().isNotFound());
        mvc.perform(post("/api/claims/CLM-NOPE/approve")).andExpect(status().isNotFound());
        mvc.perform(get("/api/runs/run-nope/claims")).andExpect(status().isNotFound());
    }
}
