package com.enterprise.banking.controller;

import com.enterprise.banking.dto.BankingDtos.*;
import com.enterprise.banking.model.AuditLog;
import com.enterprise.banking.model.FraudAlert;
import com.enterprise.banking.model.User;
import com.enterprise.banking.security.BankingUserPrincipal;
import com.enterprise.banking.service.AuditService;
import com.enterprise.banking.service.ComplianceService;
import com.enterprise.banking.service.FraudDetectionService;
import com.enterprise.banking.service.ReportingService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.web.PageableDefault;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

import java.time.Instant;
import java.util.Map;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1/fraud")
@RequiredArgsConstructor
@Tag(name = "Fraud Detection", description = "Fraud management and alert endpoints")
@SecurityRequirement(name = "BearerAuth")
@PreAuthorize("hasAnyRole('ADMIN', 'COMPLIANCE')")
class FraudController {

    private final FraudDetectionService fraudDetectionService;

    @GetMapping("/alerts")
    @Operation(summary = "Get all open fraud alerts")
    public ResponseEntity<Page<FraudAlert>> getAlerts(
            @RequestParam(defaultValue = "OPEN") FraudAlert.AlertStatus status,
            @PageableDefault(size = 20) Pageable pageable) {
        return ResponseEntity.ok(
                new org.springframework.data.domain.PageImpl<>(
                        fraudDetectionService.findHighPriorityAlerts(),
                        pageable, 0));
    }

    @PatchMapping("/alerts/{alertId}/resolve")
    @Operation(summary = "Resolve a fraud alert")
    public ResponseEntity<FraudAlert> resolveAlert(
            @PathVariable UUID alertId,
            @Valid @RequestBody ResolveFraudAlertRequest request,
            @AuthenticationPrincipal BankingUserPrincipal principal) {
        FraudAlert alert = fraudDetectionService.resolveAlert(
                alertId, principal.getId(), request.getNotes(), request.isFalsePositive());
        return ResponseEntity.ok(alert);
    }

    private java.util.List<FraudAlert> findHighPriorityAlerts() {
        return fraudDetectionService.findHighPriorityAlerts();
    }
}

@RestController
@RequestMapping("/api/v1/audit")
@RequiredArgsConstructor
@Tag(name = "Audit", description = "Audit trail endpoints")
@SecurityRequirement(name = "BearerAuth")
@PreAuthorize("hasAnyRole('ADMIN', 'AUDITOR', 'COMPLIANCE')")
class AuditController {

    private final AuditService auditService;

    @GetMapping("/entity/{entityType}/{entityId}")
    @Operation(summary = "Get audit trail for a specific entity")
    public ResponseEntity<Page<AuditLog>> getEntityAuditTrail(
            @PathVariable String entityType,
            @PathVariable String entityId,
            @PageableDefault(size = 20) Pageable pageable) {
        return ResponseEntity.ok(auditService.getAuditTrail(entityType, entityId, pageable));
    }

    @GetMapping("/actor/{actorId}")
    @Operation(summary = "Get audit trail for a specific actor")
    public ResponseEntity<Page<AuditLog>> getActorAuditTrail(
            @PathVariable UUID actorId,
            @PageableDefault(size = 20) Pageable pageable) {
        return ResponseEntity.ok(auditService.getAuditTrailByActor(actorId, pageable));
    }

    @GetMapping("/range")
    @Operation(summary = "Get audit logs within a time range")
    public ResponseEntity<Page<AuditLog>> getAuditByRange(
            @RequestParam Instant from,
            @RequestParam Instant to,
            @PageableDefault(size = 20) Pageable pageable) {
        return ResponseEntity.ok(auditService.getAuditTrailByTimeRange(from, to, pageable));
    }
}

@RestController
@RequestMapping("/api/v1/compliance")
@RequiredArgsConstructor
@Tag(name = "Compliance", description = "KYC and AML compliance endpoints")
@SecurityRequirement(name = "BearerAuth")
@PreAuthorize("hasAnyRole('ADMIN', 'COMPLIANCE')")
class ComplianceController {

    private final ComplianceService complianceService;

    @PatchMapping("/users/{userId}/kyc")
    @Operation(summary = "Update KYC status for a user")
    public ResponseEntity<Void> updateKyc(@PathVariable UUID userId,
                                           @Valid @RequestBody UpdateKycRequest request) {
        complianceService.updateKycStatus(userId, request.getKycStatus(), request.getNotes());
        return ResponseEntity.noContent().build();
    }

    @PatchMapping("/users/{userId}/risk-score")
    @Operation(summary = "Update risk score for a user")
    public ResponseEntity<Void> updateRiskScore(@PathVariable UUID userId,
                                                 @RequestParam Double score) {
        complianceService.updateRiskScore(userId, score);
        return ResponseEntity.noContent().build();
    }

    @GetMapping("/users/{userId}/risk")
    @Operation(summary = "Check if a user is high risk")
    public ResponseEntity<Map<String, Object>> checkRisk(@PathVariable UUID userId) {
        boolean highRisk = complianceService.isHighRisk(userId);
        return ResponseEntity.ok(Map.of("userId", userId, "highRisk", highRisk));
    }
}

@RestController
@RequestMapping("/api/v1/reports")
@RequiredArgsConstructor
@Tag(name = "Reports", description = "Banking reports and analytics endpoints")
@SecurityRequirement(name = "BearerAuth")
@PreAuthorize("hasAnyRole('ADMIN', 'MANAGER', 'COMPLIANCE')")
class ReportController {

    private final ReportingService reportingService;

    @GetMapping("/accounts/{accountId}/statement")
    @Operation(summary = "Generate account statement")
    public ResponseEntity<Map<String, Object>> getStatement(
            @PathVariable UUID accountId,
            @RequestParam Instant from,
            @RequestParam Instant to) {
        return ResponseEntity.ok(reportingService.generateAccountStatement(accountId, from, to));
    }

    @GetMapping("/trial-balance")
    @Operation(summary = "Generate trial balance for a period")
    public ResponseEntity<Map<String, Object>> getTrialBalance(
            @RequestParam(defaultValue = "") String period) {
        if (period.isBlank()) {
            period = java.time.YearMonth.now().format(java.time.format.DateTimeFormatter.ofPattern("yyyy-MM"));
        }
        return ResponseEntity.ok(reportingService.generateTrialBalance(period));
    }

    @GetMapping("/transactions/volume")
    @Operation(summary = "Generate transaction volume summary")
    public ResponseEntity<Map<String, Object>> getTransactionVolume(
            @RequestParam Instant from,
            @RequestParam Instant to) {
        return ResponseEntity.ok(reportingService.generateTransactionVolumeSummary(from, to));
    }

    @GetMapping("/aml")
    @Operation(summary = "Generate AML suspicious activity report")
    public ResponseEntity<Map<String, Object>> getAmlReport(
            @RequestParam Instant from,
            @RequestParam Instant to) {
        return ResponseEntity.ok(reportingService.generateAmlReport(from, to));
    }
}
