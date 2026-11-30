package com.resqnet.common.dto;

import java.io.Serializable;

/** One explainable component of an engine recommendation (mirrors IDL struct ScoreFactor). */
public record ScoreFactor(String name, String label, double weight, double normalized, String detail)
        implements Serializable {

    /** Points (out of 100) contributed to the final score. */
    public double contribution() {
        return 100.0 * weight * normalized;
    }
}
