package com.logscope.dto;

import java.util.List;
import java.util.UUID;

public record BatchLogAcceptedResponse(int accepted, List<UUID> eventIds) {
}
