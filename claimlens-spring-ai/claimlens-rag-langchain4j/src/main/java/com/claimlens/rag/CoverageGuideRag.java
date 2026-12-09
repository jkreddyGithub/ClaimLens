package com.claimlens.rag;

import com.claimlens.core.domain.Passage;
import com.claimlens.core.port.RagPort;
import dev.langchain4j.data.embedding.Embedding;
import dev.langchain4j.data.segment.TextSegment;
import dev.langchain4j.model.embedding.EmbeddingModel;
import dev.langchain4j.model.embedding.onnx.allminilml6v2.AllMiniLmL6V2EmbeddingModel;
import dev.langchain4j.store.embedding.EmbeddingSearchRequest;
import dev.langchain4j.store.embedding.EmbeddingSearchResult;
import dev.langchain4j.store.embedding.inmemory.InMemoryEmbeddingStore;
import dev.langchain4j.data.document.Metadata;

import java.util.List;

/**
 * {@link RagPort} over LangChain4j. The coverage-guide corpus is embedded
 * locally with the in-process AllMiniLm-L6-v2 model (no API key, no
 * network) and held in an {@link InMemoryEmbeddingStore}.
 *
 * <p>Mirroring the Python edition: each guide document is indexed whole
 * (the documents are short), and retrieval returns the top-k matches with
 * no score floor — an explanation can always ground itself in the guide,
 * and citations name the passages actually retrieved.
 */
public final class CoverageGuideRag implements RagPort {

    private static final String SOURCE_METADATA_KEY = "source";
    private static final String TITLE_METADATA_KEY = "title";

    private final EmbeddingModel embeddingModel;
    private final InMemoryEmbeddingStore<TextSegment> store;
    private final String embeddingMode = "minilm";

    public CoverageGuideRag() {
        this(GuideDocuments.defaults());
    }

    public CoverageGuideRag(List<GuideDoc> documents) {
        this.embeddingModel = new AllMiniLmL6V2EmbeddingModel();
        this.store = new InMemoryEmbeddingStore<>();
        List<TextSegment> segments = documents.stream()
                .filter(d -> d != null && d.text() != null && !d.text().isBlank())
                .map(d -> TextSegment.from(d.text(), Metadata.from(SOURCE_METADATA_KEY, d.sourceId())
                        .put(TITLE_METADATA_KEY, d.title())))
                .toList();
        if (!segments.isEmpty()) {
            List<Embedding> embeddings = embeddingModel.embedAll(segments).content();
            for (int i = 0; i < segments.size(); i++) {
                store.add(embeddings.get(i), segments.get(i));
            }
        }
    }

    /** The embedding mode actually in use — surfaced, never hidden. */
    public String embeddingMode() {
        return embeddingMode;
    }

    @Override
    public List<Passage> retrieve(String query, int k) {
        if (query == null || query.isBlank() || k <= 0) {
            return List.of();
        }
        Embedding queryEmbedding = embeddingModel.embed(query).content();
        EmbeddingSearchRequest request = EmbeddingSearchRequest.builder()
                .queryEmbedding(queryEmbedding)
                .maxResults(k)
                .build();
        EmbeddingSearchResult<TextSegment> result = store.search(request);
        return result.matches().stream()
                .map(match -> new Passage(
                        match.embedded().metadata().getString(SOURCE_METADATA_KEY),
                        match.embedded().metadata().getString(TITLE_METADATA_KEY),
                        match.embedded().text(),
                        match.score()))
                .toList();
    }
}
