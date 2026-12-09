package com.claimlens.rag;

import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.util.List;

/**
 * The synthetic coverage-guide corpus, shared with the Python edition:
 * six short guide documents on the classpath under {@code /corpus}.
 * Source ids are the file stems — the same ids explanations cite.
 */
public final class GuideDocuments {

    private static final List<String> FILES = List.of(
            "amounts.md", "coverage.md", "fasttrack.md",
            "fraud.md", "injury.md", "timeliness.md");

    private GuideDocuments() {
    }

    public static List<GuideDoc> defaults() {
        return FILES.stream().map(GuideDocuments::load).toList();
    }

    private static GuideDoc load(String file) {
        String path = "/corpus/" + file;
        try (InputStream in = GuideDocuments.class.getResourceAsStream(path)) {
            if (in == null) {
                throw new IllegalArgumentException("Corpus resource not found: " + path);
            }
            String text = new String(in.readAllBytes(), StandardCharsets.UTF_8).strip();
            String title = text.lines().findFirst().orElse(file).replaceFirst("^#\\s*", "").strip();
            String sourceId = file.substring(0, file.length() - ".md".length());
            return new GuideDoc(sourceId, title, text);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }
}
