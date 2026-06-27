package com.enterprise.banking.service;

import com.enterprise.banking.model.AuditLog;
import com.enterprise.banking.repository.AuditLogRepository;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.apache.commons.codec.digest.DigestUtils;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.scheduling.annotation.Async;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;

import jakarta.servlet.http.HttpServletRequest;
import java.time.Instant;
import java.util.UUID;

@Service
@RequiredArgsConstructor
@Slf4j
public class AuditService {

    private final AuditLogRepository auditLogRepository;
    private final ObjectMapper objectMapper;

    @Value("${banking.audit.retention-days:2555}")
    private int retentionDays;

    @Async
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void log(String action, String entityType, String entityId, Object oldValue, Object newValue) {
        try {
            String oldJson = oldValue != null ? objectMapper.writeValueAsString(oldValue) : null;
            String newJson = newValue != null ? objectMapper.writeValueAsString(newValue) : null;

            AuditLog auditLog = buildAuditLog(action, entityType, entityId, oldJson, newJson,
                    AuditLog.AuditSeverity.INFO, AuditLog.Outcome.SUCCESS, null);

            auditLogRepository.save(auditLog);
        } catch (Exception e) {
            log.error("Failed to write audit log for action: {}", action, e);
        }
    }

    @Async
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void logFailure(String action, String entityType, String entityId, String failureReason) {
        try {
            AuditLog auditLog = buildAuditLog(action, entityType, entityId, null, null,
                    AuditLog.AuditSeverity.ERROR, AuditLog.Outcome.FAILURE, failureReason);
            auditLogRepository.save(auditLog);
        } catch (Exception e) {
            log.error("Failed to write failure audit log", e);
        }
    }

    @Async
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void logCritical(String action, String entityType, String entityId, String description) {
        try {
            AuditLog auditLog = buildAuditLog(action, entityType, entityId, null, description,
                    AuditLog.AuditSeverity.CRITICAL, AuditLog.Outcome.SUCCESS, null);
            auditLogRepository.save(auditLog);
        } catch (Exception e) {
            log.error("Failed to write critical audit log", e);
        }
    }

    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void logSynchronous(String action, String entityType, String entityId, Object oldValue, Object newValue) {
        try {
            String oldJson = oldValue != null ? objectMapper.writeValueAsString(oldValue) : null;
            String newJson = newValue != null ? objectMapper.writeValueAsString(newValue) : null;

            AuditLog auditLog = buildAuditLog(action, entityType, entityId, oldJson, newJson,
                    AuditLog.AuditSeverity.INFO, AuditLog.Outcome.SUCCESS, null);
            auditLogRepository.save(auditLog);
        } catch (Exception e) {
            log.error("Failed to write synchronous audit log", e);
        }
    }

    private AuditLog buildAuditLog(String action, String entityType, String entityId,
                                    String oldValue, String newValue, AuditLog.AuditSeverity severity,
                                    AuditLog.Outcome outcome, String failureReason) {
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        UUID actorId = null;
        String actorUsername = "SYSTEM";
        String actorRole = "SYSTEM";

        if (auth != null && auth.isAuthenticated()) {
            actorUsername = auth.getName();
        }

        String ipAddress = extractIpAddress();
        String userAgent = extractUserAgent();

        String correlationId = org.slf4j.MDC.get("traceId");
        String requestId = UUID.randomUUID().toString();

        String checksum = DigestUtils.sha256Hex(
                action + entityType + (entityId != null ? entityId : "") +
                (newValue != null ? newValue : "") + Instant.now().toEpochMilli());

        return AuditLog.builder()
                .correlationId(correlationId)
                .actorId(actorId)
                .actorUsername(actorUsername)
                .actorRole(actorRole)
                .action(action)
                .entityType(entityType)
                .entityId(entityId)
                .oldValue(oldValue)
                .newValue(newValue)
                .severity(severity)
                .outcome(outcome)
                .failureReason(failureReason)
                .ipAddress(ipAddress)
                .userAgent(userAgent)
                .timestamp(Instant.now())
                .serviceName("banking-platform")
                .requestId(requestId)
                .checksum(checksum)
                .build();
    }

    private String extractIpAddress() {
        try {
            ServletRequestAttributes attrs = (ServletRequestAttributes) RequestContextHolder.getRequestAttributes();
            if (attrs != null) {
                HttpServletRequest request = attrs.getRequest();
                String xForwardedFor = request.getHeader("X-Forwarded-For");
                if (xForwardedFor != null && !xForwardedFor.isEmpty()) {
                    return xForwardedFor.split(",")[0].trim();
                }
                return request.getRemoteAddr();
            }
        } catch (Exception ignored) {}
        return null;
    }

    private String extractUserAgent() {
        try {
            ServletRequestAttributes attrs = (ServletRequestAttributes) RequestContextHolder.getRequestAttributes();
            if (attrs != null) {
                return attrs.getRequest().getHeader("User-Agent");
            }
        } catch (Exception ignored) {}
        return null;
    }

    @Scheduled(cron = "0 0 3 * * ?")
    @Transactional
    public void purgeOldAuditLogs() {
        Instant cutoff = Instant.now().minusSeconds((long) retentionDays * 24 * 60 * 60);
        auditLogRepository.deleteByTimestampBefore(cutoff);
        log.info("Purged audit logs older than {} days", retentionDays);
    }

    public Page<AuditLog> getAuditTrail(String entityType, String entityId, Pageable pageable) {
        return auditLogRepository.findByEntityTypeAndEntityIdOrderByTimestampDesc(entityType, entityId, pageable);
    }

    public Page<AuditLog> getAuditTrailByActor(UUID actorId, Pageable pageable) {
        return auditLogRepository.findByActorIdOrderByTimestampDesc(actorId, pageable);
    }

    public Page<AuditLog> getAuditTrailByTimeRange(Instant from, Instant to, Pageable pageable) {
        return auditLogRepository.findByTimestampRange(from, to, pageable);
    }
}
