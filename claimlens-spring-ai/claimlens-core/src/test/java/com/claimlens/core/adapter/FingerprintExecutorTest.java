package com.claimlens.core.adapter;

import com.claimlens.core.domain.ClaimCase;
import com.claimlens.core.domain.FnolRecord;
import com.claimlens.core.engine.Fingerprints;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class FingerprintExecutorTest {

    private static FnolRecord record(double amount) {
        return new FnolRecord("CLM-F", "POL-1001", "2026-09-10", "2026-09-12", "auto",
                "test", amount, false, false, null, List.of());
    }

    private static ClaimCase approvedCase(FnolRecord record) {
        ClaimCase c = new ClaimCase("run-t", record);
        c.setStatus(ClaimCase.APPROVED);
        c.setApprovedFingerprint(Fingerprints.claimFingerprint(record));
        return c;
    }

    @Test
    void fingerprintIsStableAndFieldSensitive() {
        String a = Fingerprints.claimFingerprint(record(2000));
        String b = Fingerprints.claimFingerprint(record(2000));
        assertEquals(a, b);
        assertEquals(64, a.length());
        assertNotEquals(a, Fingerprints.claimFingerprint(record(2001)));
    }

    @Test
    void dataIssuesDoNotChangeFingerprint() {
        FnolRecord withIssues = new FnolRecord("CLM-F", "POL-1001", "2026-09-10", "2026-09-12",
                "auto", "test", 2000.0, false, false, null, List.of("some derived issue"));
        assertEquals(Fingerprints.claimFingerprint(record(2000)),
                Fingerprints.claimFingerprint(withIssues));
    }

    @Test
    void executorRefusesWithoutApproval() {
        ClaimCase c = new ClaimCase("run-t", record(2000));
        c.setStatus(ClaimCase.AWAITING_APPROVAL);
        assertFalse(new SimulatorExecutor().execute(c));
        assertFalse(c.executed());
    }

    @Test
    void executorExecutesApprovedCaseOnce() {
        ClaimCase c = approvedCase(record(2000));
        SimulatorExecutor executor = new SimulatorExecutor();
        assertTrue(executor.execute(c));
        assertTrue(c.executed());
        assertEquals(ClaimCase.EXECUTED, c.status());
        assertEquals(1, c.executionCount());
        assertFalse(executor.execute(c)); // idempotent
        assertEquals(1, c.executionCount());
    }

    @Test
    void changedRecordVoidsApproval() {
        FnolRecord original = record(2000);
        ClaimCase c = approvedCase(original);
        c.setRecord(original.withEstimatedAmount(1200.0));
        assertFalse(new SimulatorExecutor().execute(c));
        assertFalse(c.executed());
    }

    @Test
    void rejectedCaseNeverExecutes() {
        ClaimCase c = approvedCase(record(2000));
        c.setStatus(ClaimCase.REJECTED);
        assertFalse(new SimulatorExecutor().execute(c));
        assertFalse(c.executed());
    }
}
