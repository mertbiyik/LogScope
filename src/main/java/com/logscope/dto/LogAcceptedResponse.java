package com.logscope.dto;

import java.util.UUID;

public record LogAcceptedResponse(int accepted, UUID eventId) {
}
