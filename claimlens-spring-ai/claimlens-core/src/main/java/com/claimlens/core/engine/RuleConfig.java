package com.claimlens.core.engine;

/**
 * Thresholds for the C1–C5 engine, loaded from the versioned rule file
 * ({@code rules/coverage-rules.txt}, shared with the Python edition). A
 * coverage-guide update is a data change in that file, not a code change.
 */
public record RuleConfig(
        String version,
        int lateReportDays,
        double autoApprovalThreshold,
        double nearThresholdBandPct) {

    public static RuleConfig load(String ruleFileText) {
        String version = null;
        Integer late = null;
        Double threshold = null;
        Double band = null;
        for (String raw : ruleFileText.split("\\R")) {
            String line = raw.strip();
            if (line.isEmpty() || line.startsWith("#") || !line.contains("=")) {
                continue;
            }
            int eq = line.indexOf('=');
            String key = line.substring(0, eq).strip();
            String value = line.substring(eq + 1).strip();
            switch (key) {
                case "version" -> version = value;
                case "late_report_days" -> late = Integer.parseInt(value);
                case "auto_approval_threshold" -> threshold = Double.parseDouble(value);
                case "near_threshold_band_pct" -> band = Double.parseDouble(value);
                default -> {
                    // Unknown keys are ignored, as in the Python loader.
                }
            }
        }
        if (version == null || late == null || threshold == null || band == null) {
            throw new IllegalArgumentException("Rule file is missing required keys");
        }
        return new RuleConfig(version, late, threshold, band);
    }
}
