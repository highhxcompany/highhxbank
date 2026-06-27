package com.enterprise.banking.event;

import com.enterprise.banking.model.Account;
import com.enterprise.banking.model.Transaction;
import lombok.Getter;
import org.springframework.context.ApplicationEvent;

import java.time.Instant;

@Getter
public class AccountEvent extends ApplicationEvent {

    public enum EventType { CREATED, FROZEN, UNFROZEN, CLOSED, SUSPENDED, DORMANT }

    private final EventType eventType;
    private final Account account;
    private final Instant occurredAt;

    public AccountEvent(EventType eventType, Account account) {
        super(account);
        this.eventType = eventType;
        this.account = account;
        this.occurredAt = Instant.now();
    }
}
