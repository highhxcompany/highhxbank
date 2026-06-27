package com.enterprise.banking.model;

import jakarta.persistence.*;
import lombok.*;
import org.hibernate.annotations.Immutable;

import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "audit_logs", indexes = {
        @Index(name = "idx_audit_entity", columnList = "entity_type,entity_id"),
        @Index(name = "idx_audit_actor", columnList = "actor_id"),
        @Index(name = "idx_audit_action", columnList = "action"),
        @Index(name = "idx_audit_timestamp", columnList = "timestamp"),
        @Index(name = "idx_audit_correlation", columnList = "correlation_id")
})
@Immutable
@Getter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class AuditLog {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    @Column(name = "id", updatable = false, nullable = false)
    private UUID id;

    @Column(name = "correlation_id", length = 36)
    private String correlationId;

    @Column(name = "session_id", length = 36)
    private String sessionId;

    @Column(name = "actor_id")
    private UUID actorId;

    @Column(name = "actor_username", length = 100)
    private String actorUsername;

    @Column(name = "actor_role", length = 50)
    private String actorRole;

    @Column(name = "action", nullable = false, length = 100)
    private String action;

    @Column(name = "entity_type", nullable = false, length = 100)
    private String entityType;

    @Column(name = "entity_id", length = 36)
    private String entityId;

    @Column(name = "old_value", columnDefinition = "TEXT")
    private String oldValue;

    @Column(name = "new_value", columnDefinition = "TEXT")
    private String newValue;

    @Column(name = "description", length = 2000)
    private String description;

    @Column(name = "ip_address", length = 45)
    private String ipAddress;

    @Column(name = "user_agent", length = 500)
    private String userAgent;

    @Column(name = "geolocation", length = 100)
    private String geolocation;

    @Enumerated(EnumType.STRING)
    @Column(name = "severity", nullable = false)
    private AuditSeverity severity;

    @Enumerated(EnumType.STRING)
    @Column(name = "outcome", nullable = false)
    private Outcome outcome;

    @Column(name = "failure_reason", length = 500)
    private String failureReason;

    @Column(name = "timestamp", nullable = false)
    private Instant timestamp;

    @Column(name = "service_name", length = 100)
    private String serviceName;

    @Column(name = "method_name", length = 200)
    private String methodName;

    @Column(name = "request_id", length = 36)
    private String requestId;

    @Column(name = "duration_ms")
    private Long durationMs;

    @Column(name = "checksum", length = 64)
    private String checksum;

    public enum AuditSeverity {
        INFO, WARNING, ERROR, CRITICAL
    }

    public enum Outcome {
        SUCCESS, FAILURE, PARTIAL
    }
}
