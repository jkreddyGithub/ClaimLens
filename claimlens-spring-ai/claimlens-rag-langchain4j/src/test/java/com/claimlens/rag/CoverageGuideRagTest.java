package com.claimlens.rag;

import com.claimlens.core.domain.Passage;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class CoverageGuideRagTest {

    private static final CoverageGuideRag RAG = new CoverageGuideRag();

    private static List<String> sources(String query, int k) {
        return RAG.retrieve(query, k).stream().map(Passage::sourceId).toList();
    }

    @Test
    void corpusHasSixDocuments() {
        assertEquals(6, GuideDocuments.defaults().size());
        assertEquals("minilm", RAG.embeddingMode());
    }

    @Test
    void coverageQueryFindsCoverageGuide() {
        assertTrue(sources("coverage active policy period not found", 3).contains("coverage"));
    }

    @Test
    void injuryQueryFindsInjuryGuide() {
        assertTrue(sources("injury claim specialist handling escalation", 3).contains("injury"));
    }

    @Test
    void timelinessQueryFindsTimelinessGuide() {
        assertTrue(sources("late reporting timeliness thirty days", 3).contains("timeliness"));
    }

    @Test
    void fraudQueryFindsFraudGuide() {
        assertTrue(sources("fraud indicators duplicate claim theft police report threshold", 3)
                .contains("fraud"));
    }

    @Test
    void amountsQueryFindsAmountsGuide() {
        assertTrue(sources("estimate deductible limit amount routing", 3).contains("amounts"));
    }

    @Test
    void cleanQueryFindsFastTrackGuide() {
        assertTrue(sources("fast-track criteria active policy timely no injury", 3).contains("fasttrack"));
    }

    @Test
    void passagesCarryTitlesAndText() {
        List<Passage> passages = RAG.retrieve("injury claim specialist handling escalation", 2);
        assertFalse(passages.isEmpty());
        assertTrue(passages.stream().allMatch(p -> p.title() != null && !p.title().isBlank()));
        assertTrue(passages.stream().allMatch(p -> p.text() != null && p.text().length() > 40));
    }

    @Test
    void blankQueryReturnsEmpty() {
        assertTrue(RAG.retrieve("  ", 3).isEmpty());
        assertTrue(RAG.retrieve("injury", 0).isEmpty());
    }
}
