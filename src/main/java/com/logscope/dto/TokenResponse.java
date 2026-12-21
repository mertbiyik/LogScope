package com.logscope.dto;

public record TokenResponse(String accessToken, String tokenType, long expiresIn) {
}
