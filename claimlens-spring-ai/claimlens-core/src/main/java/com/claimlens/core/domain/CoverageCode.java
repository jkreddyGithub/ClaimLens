package com.claimlens.core.domain;

/** Coverage rule families. Strength order for routing: C1 &gt; C3 &gt; C5 &gt; C2 &gt; C4. */
public enum CoverageCode {
    C1, // coverage
    C2, // timeliness
    C3, // injury
    C4, // amount
    C5  // fraud indicators
}
