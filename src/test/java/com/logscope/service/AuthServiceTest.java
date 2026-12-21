package com.logscope.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.logscope.domain.Role;
import com.logscope.domain.User;
import com.logscope.dto.LoginRequest;
import com.logscope.dto.RegisterRequest;
import com.logscope.dto.TokenResponse;
import com.logscope.dto.UserResponse;
import com.logscope.exception.EmailAlreadyExistsException;
import com.logscope.exception.InvalidCredentialsException;
import com.logscope.repository.UserRepository;
import com.logscope.security.JwtService;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.crypto.password.PasswordEncoder;

@ExtendWith(MockitoExtension.class)
class AuthServiceTest {

    private static final Instant FIXED_TIME = Instant.parse("2026-01-01T10:00:00Z");

    @Mock
    private UserRepository userRepository;

    @Mock
    private PasswordEncoder passwordEncoder;

    @Mock
    private JwtService jwtService;

    private AuthService authService;

    @BeforeEach
    void setUp() {
        when(passwordEncoder.encode("logscope-dummy-password-for-timing-mitigation")).thenReturn("dummy-hash");
        authService = new AuthService(
                userRepository,
                passwordEncoder,
                jwtService,
                Clock.fixed(FIXED_TIME, ZoneOffset.UTC));
    }

    @Test
    void registerNormalizesEmailAndHashesPassword() {
        when(userRepository.existsByEmail("alice@example.com")).thenReturn(false);
        when(passwordEncoder.encode("secret123")).thenReturn("bcrypt-hash");
        when(userRepository.saveAndFlush(any(User.class))).thenAnswer(inv -> inv.getArgument(0));

        UserResponse response = authService.register(
                new RegisterRequest("  Alice@Example.COM ", "secret123", "  Alice Doe  "));

        assertThat(response.email()).isEqualTo("alice@example.com");
        assertThat(response.fullName()).isEqualTo("Alice Doe");
        assertThat(response.role()).isEqualTo(Role.USER);
        assertThat(response.createdAt()).isEqualTo(FIXED_TIME);

        ArgumentCaptor<User> captor = ArgumentCaptor.forClass(User.class);
        verify(userRepository).saveAndFlush(captor.capture());
        assertThat(captor.getValue().getPasswordHash()).isEqualTo("bcrypt-hash");
    }

    @Test
    void registerDuplicateEmailThrowsConflict() {
        when(userRepository.existsByEmail("alice@example.com")).thenReturn(true);

        assertThatThrownBy(() -> authService.register(
                new RegisterRequest("alice@example.com", "secret123", "Alice")))
                .isInstanceOf(EmailAlreadyExistsException.class);
    }

    @Test
    void loginSuccessReturnsBearerToken() {
        User user = new User(
                UUID.randomUUID(), "alice@example.com", "bcrypt-hash", "Alice", Role.USER, FIXED_TIME, FIXED_TIME);
        when(userRepository.findByEmail("alice@example.com")).thenReturn(Optional.of(user));
        when(passwordEncoder.matches("secret123", "bcrypt-hash")).thenReturn(true);
        when(jwtService.generateToken(user)).thenReturn("signed.jwt.token");
        when(jwtService.expirationSeconds()).thenReturn(3600L);

        TokenResponse token = authService.login(new LoginRequest("ALICE@example.com", "secret123"));

        assertThat(token.accessToken()).isEqualTo("signed.jwt.token");
        assertThat(token.tokenType()).isEqualTo("Bearer");
        assertThat(token.expiresIn()).isEqualTo(3600L);
    }

    @Test
    void loginWrongPasswordThrowsInvalidCredentials() {
        User user = new User(
                UUID.randomUUID(), "alice@example.com", "bcrypt-hash", "Alice", Role.USER, FIXED_TIME, FIXED_TIME);
        when(userRepository.findByEmail("alice@example.com")).thenReturn(Optional.of(user));
        when(passwordEncoder.matches("wrong", "bcrypt-hash")).thenReturn(false);

        assertThatThrownBy(() -> authService.login(new LoginRequest("alice@example.com", "wrong")))
                .isInstanceOf(InvalidCredentialsException.class)
                .hasMessage("Invalid email or password");
    }

    @Test
    void loginUnknownEmailPerformsDummyMatchAndThrowsInvalidCredentials() {
        when(userRepository.findByEmail("missing@example.com")).thenReturn(Optional.empty());

        assertThatThrownBy(() -> authService.login(new LoginRequest("missing@example.com", "secret123")))
                .isInstanceOf(InvalidCredentialsException.class)
                .hasMessage("Invalid email or password");

        verify(passwordEncoder).matches(eq("secret123"), eq("dummy-hash"));
    }
}
