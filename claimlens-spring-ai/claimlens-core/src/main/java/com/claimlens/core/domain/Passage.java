package com.claimlens.core.domain;

/** One retrieved coverage-guide passage. */
public record Passage(String sourceId, String title, String text, double score) {
}
