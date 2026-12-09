package com.claimlens.core.adapter;

import com.claimlens.core.engine.RuleConfig;

import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;

/**
 * Access to the synthetic data pack shipped on the core classpath:
 * the versioned rule file, policy store, claim history, sample batches,
 * and the golden dataset — the same files as the Python edition.
 */
public final class DataPack {

    public static final String RULES = "/rules/coverage-rules.txt";
    public static final String POLICIES = "/data/policies.json";
    public static final String HISTORY = "/data/claim_history.json";
    public static final String GOLDEN = "/data/golden.json";

    private DataPack() {
    }

    public static String read(String classpathPath) {
        try (InputStream in = DataPack.class.getResourceAsStream(classpathPath)) {
            if (in == null) {
                throw new IllegalArgumentException("Classpath resource not found: " + classpathPath);
            }
            return new String(in.readAllBytes(), StandardCharsets.UTF_8);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    public static RuleConfig ruleConfig() {
        return RuleConfig.load(read(RULES));
    }

    public static InMemoryPolicyStore policyStore() {
        return InMemoryPolicyStore.fromJson(read(POLICIES));
    }

    public static InMemoryClaimHistory claimHistory() {
        return InMemoryClaimHistory.fromJson(read(HISTORY));
    }

    public static String sampleJson(String name) {
        return read("/data/" + name);
    }

    public static String goldenJson() {
        return read(GOLDEN);
    }
}
