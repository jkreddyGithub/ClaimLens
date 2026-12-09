package com.claimlens.rag;

/** One coverage-guide document: source id (citation key), title, full text. */
public record GuideDoc(String sourceId, String title, String text) {
}
