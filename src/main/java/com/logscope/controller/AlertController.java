package com.logscope.controller;

import com.logscope.dto.AlertEventResponse;
import com.logscope.dto.AlertRuleResponse;
import com.logscope.dto.CreateAlertRuleRequest;
import com.logscope.dto.UpdateAlertRuleStatusRequest;
import com.logscope.security.AuthenticatedUser;
import com.logscope.service.AlertRuleService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.responses.ApiResponses;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import java.util.List;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/projects/{projectId}/alerts")
@Tag(name = "Alerts", description = "Threshold-based log alerting rules and triggered alert history")
public class AlertController {

    private final AlertRuleService alertRuleService;

    public AlertController(AlertRuleService alertRuleService) {
        this.alertRuleService = alertRuleService;
    }

    @PostMapping("/rules")
    @ResponseStatus(HttpStatus.CREATED)
    @Operation(summary = "Create a threshold alert rule for a project")
    @ApiResponses({
        @ApiResponse(responseCode = "201", description = "Alert rule created"),
        @ApiResponse(responseCode = "400", description = "Validation error or invalid webhook URL"),
        @ApiResponse(responseCode = "401", description = "Authentication required"),
        @ApiResponse(responseCode = "404", description = "Project not found"),
        @ApiResponse(responseCode = "409", description = "Alert rule name already exists for this project")
    })
    public AlertRuleResponse createRule(
            @AuthenticationPrincipal AuthenticatedUser currentUser,
            @PathVariable UUID projectId,
            @Valid @RequestBody CreateAlertRuleRequest request) {
        return alertRuleService.create(currentUser.id(), projectId, request);
    }

    @GetMapping("/rules")
    @Operation(summary = "List alert rules configured for a project")
    @ApiResponses({
        @ApiResponse(responseCode = "200", description = "Alert rules listed"),
        @ApiResponse(responseCode = "401", description = "Authentication required"),
        @ApiResponse(responseCode = "404", description = "Project not found")
    })
    public List<AlertRuleResponse> listRules(
            @AuthenticationPrincipal AuthenticatedUser currentUser,
            @PathVariable UUID projectId) {
        return alertRuleService.listRules(currentUser.id(), projectId);
    }

    @PatchMapping("/rules/{ruleId}")
    @Operation(summary = "Enable or disable an alert rule")
    @ApiResponses({
        @ApiResponse(responseCode = "200", description = "Alert rule status updated"),
        @ApiResponse(responseCode = "400", description = "Validation error or invalid UUID"),
        @ApiResponse(responseCode = "401", description = "Authentication required"),
        @ApiResponse(responseCode = "404", description = "Project or alert rule not found")
    })
    public AlertRuleResponse updateRuleStatus(
            @AuthenticationPrincipal AuthenticatedUser currentUser,
            @PathVariable UUID projectId,
            @PathVariable UUID ruleId,
            @Valid @RequestBody UpdateAlertRuleStatusRequest request) {
        return alertRuleService.updateStatus(currentUser.id(), projectId, ruleId, request);
    }

    @DeleteMapping("/rules/{ruleId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @Operation(summary = "Delete an alert rule and its event history")
    @ApiResponses({
        @ApiResponse(responseCode = "204", description = "Alert rule deleted"),
        @ApiResponse(responseCode = "400", description = "Invalid UUID"),
        @ApiResponse(responseCode = "401", description = "Authentication required"),
        @ApiResponse(responseCode = "404", description = "Project or alert rule not found")
    })
    public void deleteRule(
            @AuthenticationPrincipal AuthenticatedUser currentUser,
            @PathVariable UUID projectId,
            @PathVariable UUID ruleId) {
        alertRuleService.delete(currentUser.id(), projectId, ruleId);
    }

    @GetMapping("/events")
    @Operation(summary = "List the 50 most recent triggered alert events for a project")
    @ApiResponses({
        @ApiResponse(responseCode = "200", description = "Alert events listed"),
        @ApiResponse(responseCode = "401", description = "Authentication required"),
        @ApiResponse(responseCode = "404", description = "Project not found")
    })
    public List<AlertEventResponse> listEvents(
            @AuthenticationPrincipal AuthenticatedUser currentUser,
            @PathVariable UUID projectId) {
        return alertRuleService.listEvents(currentUser.id(), projectId);
    }
}
