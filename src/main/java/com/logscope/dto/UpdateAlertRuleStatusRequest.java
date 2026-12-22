package com.logscope.dto;

import jakarta.validation.constraints.NotNull;

public record UpdateAlertRuleStatusRequest(
        @NotNull(message = "Enabled flag is required")
        Boolean enabled) {
}
