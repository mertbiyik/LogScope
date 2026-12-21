package com.logscope.security;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.logscope.config.JwtProperties;
import com.logscope.domain.Role;
import com.logscope.domain.User;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class JwtServiceTest {

    private static final String SECRET = "test-secret-test-secret-test-secret-123456";
    private static final String OTHER_SECRET = "other-secret-other-secret-other-secret-999";
    private static final Instant BASE_TIME = Instant.parse("2026-01-01T12:00:00Z");

    @Test
    void generateAndParseRoundTripReturnsAuthenticatedUser() {
        Clock clock = Clock.fixed(BASE_TIME, ZoneOffset.UTC);
        JwtService jwtService = new JwtService(new JwtProperties(SECRET, 3_600_000L), clock);
        User user = sampleUser();

        String token = jwtService.generateToken(user);
        Optional<AuthenticatedUser> parsed = jwtService.parse(token);

        assertThat(parsed).isPresent();
        assertThat(parsed.get().id()).isEqualTo(user.getId());
        assertThat(parsed.get().email()).isEqualTo(user.getEmail());
        assertThat(parsed.get().role()).isEqualTo(Role.USER);
        assertThat(jwtService.expirationSeconds()).isEqualTo(3600L);
    }

    @Test
    void expiredTokenReturnsEmpty() {
        Clock issueClock = Clock.fixed(BASE_TIME, ZoneOffset.UTC);
        JwtService issuer = new JwtService(new JwtProperties(SECRET, 60_000L), issueClock);
        String token = issuer.generateToken(sampleUser());

        Clock expiredClock = Clock.fixed(BASE_TIME.plus(Duration.ofSeconds(61)), ZoneOffset.UTC);
        JwtService verifier = new JwtService(new JwtProperties(SECRET, 60_000L), expiredClock);

        assertThat(verifier.parse(token)).isEmpty();
    }

    @Test
    void tokenSignedWithDifferentSecretReturnsEmpty() {
        Clock clock = Clock.fixed(BASE_TIME, ZoneOffset.UTC);
        JwtService issuer = new JwtService(new JwtProperties(SECRET, 3_600_000L), clock);
        JwtService verifier = new JwtService(new JwtProperties(OTHER_SECRET, 3_600_000L), clock);

        String token = issuer.generateToken(sampleUser());

        assertThat(verifier.parse(token)).isEmpty();
    }

    @Test
    void malformedOrBlankTokenReturnsEmpty() {
        Clock clock = Clock.fixed(BASE_TIME, ZoneOffset.UTC);
        JwtService jwtService = new JwtService(new JwtProperties(SECRET, 3_600_000L), clock);

        assertThat(jwtService.parse("not-a-jwt")).isEmpty();
        assertThat(jwtService.parse("")).isEmpty();
        assertThat(jwtService.parse(null)).isEmpty();
    }

    @Test
    void shortSecretIsRejected() {
        Clock clock = Clock.fixed(BASE_TIME, ZoneOffset.UTC);

        assertThatThrownBy(() -> new JwtService(new JwtProperties("too-short", 3_600_000L), clock))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("32 bytes");
    }

    private User sampleUser() {
        return new User(
                UUID.randomUUID(),
                "alice@example.com",
                "hashed",
                "Alice Example",
                Role.USER,
                BASE_TIME,
                BASE_TIME);
    }
}
