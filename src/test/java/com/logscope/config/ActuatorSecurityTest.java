package com.logscope.config;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.logscope.domain.Role;
import com.logscope.domain.User;
import com.logscope.exception.ErrorResponseFactory;
import com.logscope.exception.GlobalExceptionHandler;
import com.logscope.security.JwtService;
import com.logscope.security.RestAccessDeniedHandler;
import com.logscope.security.RestAuthenticationEntryPoint;
import com.logscope.support.TestJwtPropertiesConfig;
import java.time.Instant;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpHeaders;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RestController;

@WebMvcTest(controllers = ActuatorSecurityTest.StubActuatorController.class)
@Import({
    SecurityConfig.class,
    JwtService.class,
    RestAuthenticationEntryPoint.class,
    RestAccessDeniedHandler.class,
    ErrorResponseFactory.class,
    GlobalExceptionHandler.class,
    ClockConfig.class,
    TestJwtPropertiesConfig.class,
    ActuatorSecurityTest.StubActuatorController.class
})
@TestPropertySource(properties = {
    "logscope.security.jwt.secret=test-secret-test-secret-test-secret-123456",
    "logscope.security.jwt.expiration-ms=3600000"
})
class ActuatorSecurityTest {

    private static final Instant NOW = Instant.parse("2026-12-21T12:00:00Z");

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private JwtService jwtService;

    @Test
    void permitsGetOnHealthProbesAndPrometheusWithoutAuthentication() throws Exception {
        mockMvc.perform(get("/actuator/health"))
                .andExpect(status().isOk());

        mockMvc.perform(get("/actuator/health/liveness"))
                .andExpect(status().isOk());

        mockMvc.perform(get("/actuator/health/readiness"))
                .andExpect(status().isOk());

        mockMvc.perform(get("/actuator/prometheus"))
                .andExpect(status().isOk());
    }

    @Test
    void restrictsOtherActuatorEndpointsAndNonGetMethods() throws Exception {
        mockMvc.perform(get("/actuator/info"))
                .andExpect(status().isUnauthorized());

        mockMvc.perform(get("/actuator/env"))
                .andExpect(status().isUnauthorized());

        mockMvc.perform(post("/actuator/prometheus"))
                .andExpect(status().isUnauthorized());

        String token = jwtService.generateToken(
                new User(UUID.randomUUID(), "ops@example.com", "hash", "Ops", Role.USER, NOW, NOW));

        mockMvc.perform(get("/actuator/info")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + token))
                .andExpect(status().isOk());
    }

    @RestController
    static class StubActuatorController {

        @GetMapping("/actuator/health")
        String health() {
            return "ok";
        }

        @GetMapping("/actuator/health/liveness")
        String liveness() {
            return "ok";
        }

        @GetMapping("/actuator/health/readiness")
        String readiness() {
            return "ok";
        }

        @GetMapping("/actuator/prometheus")
        String prometheus() {
            return "metrics";
        }

        @PostMapping("/actuator/prometheus")
        String postPrometheus() {
            return "blocked";
        }

        @GetMapping("/actuator/info")
        String info() {
            return "info";
        }
    }
}
