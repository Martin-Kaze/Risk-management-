package com.martin.risk.api;

import com.martin.risk.engine.Decision;
import jakarta.validation.constraints.NotNull;

public record ReviewRequest(@NotNull Decision decision) {
}
