package com.logscope.exception;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import org.springframework.http.HttpMethod;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.servlet.resource.NoResourceFoundException;

@RestController
class TestController {

    @PostMapping("/test/validation")
    void validate(@Valid @RequestBody TestRequest request) {
    }

    @GetMapping("/test/not-found")
    void notFound() throws NoResourceFoundException {
        throw new NoResourceFoundException(HttpMethod.GET, "/test/not-found");
    }

    @GetMapping("/test/error")
    void error() {
        throw new IllegalStateException("sensitive internal detail");
    }

    record TestRequest(@NotBlank(message = "must not be blank") String name) {
    }
}
