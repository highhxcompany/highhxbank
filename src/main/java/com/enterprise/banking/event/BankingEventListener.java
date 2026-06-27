package com.enterprise.banking.event;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.context.event.EventListener;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Component;

import java.util.Map;

@Component
@RequiredArgsConstructor
@Slf4j
public class BankingEventListener {

    private final KafkaTemplate<String, Object> kafkaTemplate;

    private static final String TOPIC_ACCOUNTS = "banking.events.accounts";
    private static final String TOPIC_TRANSACTIONS = "banking.events.transactions";

    @Async
    @EventListener
    public void onAccountEvent(AccountEvent event) {
        try {
            Map<String, Object> payload = Map.of(
                    "eventType", event.getEventType().name(),
                    "accountId", event.getAccount().getId().toString(),
                    "accountNumber", event.getAccount().getAccountNumber(),
                    "status", event.getAccount().getStatus().name(),
                    "occurredAt", event.getOccurredAt().toString()
            );
            kafkaTemplate.send(TOPIC_ACCOUNTS, event.getAccount().getId().toString(), payload);
        } catch (Exception e) {
            log.error("Failed to publish account event: {}", event.getEventType(), e);
        }
    }

    @Async
    @EventListener
    public void onTransactionEvent(TransactionEvent event) {
        try {
            Map<String, Object> payload = Map.of(
                    "eventType", event.getEventType().name(),
                    "transactionId", event.getTransaction().getId() != null
                            ? event.getTransaction().getId().toString() : "",
                    "referenceNumber", event.getTransaction().getReferenceNumber(),
                    "status", event.getTransaction().getStatus().name(),
                    "amount", event.getTransaction().getAmount(),
                    "currency", event.getTransaction().getCurrency(),
                    "occurredAt", event.getOccurredAt().toString()
            );
            kafkaTemplate.send(TOPIC_TRANSACTIONS, event.getTransaction().getReferenceNumber(), payload);
        } catch (Exception e) {
            log.error("Failed to publish transaction event: {}", event.getEventType(), e);
        }
    }
}
