package com.claimlens.core.port;

import com.claimlens.core.domain.Policy;

/** Read-only policy store. Returns null when the policy is not found — never invents data. */
public interface PolicyStorePort {
    Policy getPolicy(String policyNumber);
}
