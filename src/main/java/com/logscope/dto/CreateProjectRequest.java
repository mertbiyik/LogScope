package com.logscope.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record CreateProjectRequest(
        @NotBlank(message = "Project name must not be blank")
        @Size(max = 100, message = "Project name must be at most 100 characters")
        String name,

        @Size(max = 1000, message = "Project description must be at most 1000 characters")
        String description) {
}
