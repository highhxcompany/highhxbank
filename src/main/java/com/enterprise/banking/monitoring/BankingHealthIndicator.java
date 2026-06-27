package com.enterprise.banking.monitoring;

import com.enterprise.banking.repository.AccountRepository;
import com.enterprise.banking.repository.FraudAlertRepository;
import com.enterprise.banking.repository.TransactionRepository;
import io.micrometer.core.instrument.Gauge;
import io.micrometer.core.instrument.MeterRegistry;
import jakarta.annotation.PostConstruct;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.actuate.health.Health;
import org.springframework.boot.actuate.health.HealthIndicator;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Component;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.concurrent.atomic.AtomicLong;

@Component("bankingHealthIndicator")
@RequiredArgsConstructor
@Slf4j
public class BankingHealthIndicator implements HealthIndicator {

    private final AccountRepository accountRepository;
    private final TransactionRepository transactionRepository;
    private final FraudAlertRepository fraudAlertRepository;
    private final MeterRegistry meterRegistry;

    private final AtomicLong openFraudAlerts = new AtomicLong(0);
    private final AtomicLong pendingTransactions = new AtomicLong(0);

    @PostConstruct
    public void registerMetrics() {
        Gauge.builder("banking.fraud.alerts.open", openFraudAlerts, AtomicLong::get)
                .description("Number of open fraud alerts")
                .register(meterRegistry);

        Gauge.builder("banking.transactions.pending", pendingTransactions, AtomicLong::get)
                .description("Number of pending transactions")
                .register(meterRegistry);
    }

    @Override
    public Health health() {
        try {
            long staleCount = transactionRepository
                    .findStaleTransactions(Instant.now().minus(30, ChronoUnit.MINUTES))
                    .size();

            long openAlerts = fraudAlertRepository
                    .countByAccountIdAndStatusAndCreatedAtAfter(
                            null, com.enterprise.banking.model.FraudAlert.AlertStatus.OPEN,
                            Instant.now().minus(24, ChronoUnit.HOURS));

            pendingTransactions.set(staleCount);
            openFraudAlerts.set(openAlerts);

            if (staleCount > 100) {
                return Health.down()
                        .withDetail("staleTransactions", staleCount)
                        .withDetail("message", "Too many stale transactions")
                        .build();
            }

            return Health.up()
                    .withDetail("staleTransactions", staleCount)
                    .withDetail("openFraudAlerts", openAlerts)
                    .withDetail("status", "All systems operational")
                    .build();
        } catch (Exception e) {
            log.error("Health check failed", e);
            return Health.down(e).build();
        }
    }
}
