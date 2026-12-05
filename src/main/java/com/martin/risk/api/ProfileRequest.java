package com.martin.risk.api;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;

public record ProfileRequest(@Min(1) @Max(100) int reviewThreshold, @Min(1) @Max(100) int blockThreshold) {
}
