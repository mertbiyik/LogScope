package com.logscope.controller;

import com.logscope.dto.LoginRequest;
import com.logscope.dto.RegisterRequest;
import com.logscope.dto.TokenResponse;
import com.logscope.dto.UserResponse;
import com.logscope.security.AuthenticatedUser;
import com.logscope.service.AuthService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.responses.ApiResponses;
import io.swagger.v3.oas.annotations.security.SecurityRequirements;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/auth")
@Tag(name = "Authentication", description = "User registration, JWT login, and profile endpoints")
public class AuthController {

    private final AuthService authService;

    public AuthController(AuthService authService) {
        this.authService = authService;
    }

    @PostMapping("/register")
    @ResponseStatus(HttpStatus.CREATED)
    @SecurityRequirements()
    @Operation(summary = "Register a new user account")
    @ApiResponses({
        @ApiResponse(responseCode = "201", description = "User registered successfully"),
        @ApiResponse(responseCode = "400", description = "Validation error or malformed request body"),
        @ApiResponse(responseCode = "409", description = "Email is already registered")
    })
    public UserResponse register(@Valid @RequestBody RegisterRequest request) {
        return authService.register(request);
    }

    @PostMapping("/login")
    @SecurityRequirements()
    @Operation(summary = "Authenticate and receive a stateless JWT access token")
    @ApiResponses({
        @ApiResponse(responseCode = "200", description = "Authentication succeeded"),
        @ApiResponse(responseCode = "400", description = "Validation error or malformed request body"),
        @ApiResponse(responseCode = "401", description = "Invalid email or password")
    })
    public TokenResponse login(@Valid @RequestBody LoginRequest request) {
        return authService.login(request);
    }

    @GetMapping("/me")
    @Operation(summary = "Get the currently authenticated user profile")
    @ApiResponses({
        @ApiResponse(responseCode = "200", description = "Profile retrieved"),
        @ApiResponse(responseCode = "401", description = "Authentication required")
    })
    public UserResponse me(@AuthenticationPrincipal AuthenticatedUser currentUser) {
        return authService.me(currentUser.id());
    }
}
