package com.enterprise.banking.service;

import com.enterprise.banking.model.FraudAlert;
import com.enterprise.banking.repository.FraudAlertRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.util.List;

// Separate thin facade keeping FraudDetectionService non-circular
@Service
@RequiredArgsConstructor
class FraudQueryService {

    private final FraudAlertRepository fraudAlertRepository;

    public List<FraudAlert> findHighPriorityAlerts() {
        return fraudAlertRepository.findHighPriorityAlerts();
    }
}
