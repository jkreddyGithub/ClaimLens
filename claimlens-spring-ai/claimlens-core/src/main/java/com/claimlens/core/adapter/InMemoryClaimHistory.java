package com.claimlens.core.adapter;

import com.claimlens.core.domain.HistoryEntry;
import com.claimlens.core.port.ClaimHistoryPort;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** In-memory {@link ClaimHistoryPort} over the synthetic history pack. */
public final class InMemoryClaimHistory implements ClaimHistoryPort {

    private static final ObjectMapper MAPPER = new ObjectMapper();

    private final Map<String, List<HistoryEntry>> byPolicy = new LinkedHashMap<>();

    public InMemoryClaimHistory(List<HistoryEntry> entries) {
        for (HistoryEntry entry : entries) {
            byPolicy.computeIfAbsent(entry.policyNumber(), k -> new ArrayList<>()).add(entry);
        }
    }

    @Override
    public List<HistoryEntry> historyFor(String policyNumber) {
        return List.copyOf(byPolicy.getOrDefault(policyNumber, List.of()));
    }

    /** Parse the {@code {"history":[...]}} pack format shared with the Python edition. */
    public static InMemoryClaimHistory fromJson(String json) {
        try {
            JsonNode root = MAPPER.readTree(json);
            List<HistoryEntry> entries = new ArrayList<>();
            for (JsonNode h : root.get("history")) {
                entries.add(new HistoryEntry(
                        h.get("claim_id").asText(),
                        h.get("policy_number").asText(),
                        h.get("incident_date").asText(),
                        h.get("claim_type").asText(),
                        h.get("status").asText()));
            }
            return new InMemoryClaimHistory(entries);
        } catch (Exception e) {
            throw new IllegalArgumentException("Cannot parse claim-history pack", e);
        }
    }
}
