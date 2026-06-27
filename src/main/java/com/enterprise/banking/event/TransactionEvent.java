package com.enterprise.banking.event;

import com.enterprise.banking.model.Transaction;
import lombok.Getter;
import org.springframework.context.ApplicationEvent;

import java.time.Instant;

@Getter
public class TransactionEvent extends ApplicationEvent {

    public enum EventType { INITIATED, COMPLETED, FAILED, REVERSED, APPROVED, REJECTED }

    private final EventType eventType;
    private final Transaction transaction;
    private final Instant occurredAt;

    public TransactionEvent(EventType eventType, Transaction transaction) {
        super(transaction);
        this.eventType = eventType;
        this.transaction = transaction;
        this.occurredAt = Instant.now();
    }
}
