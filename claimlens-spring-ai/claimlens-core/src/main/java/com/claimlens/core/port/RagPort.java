package com.claimlens.core.port;

import com.claimlens.core.domain.Passage;

import java.util.List;

/** Retrieval over the coverage-guide corpus. Returns passages with source ids. */
public interface RagPort {
    List<Passage> retrieve(String query, int k);
}
