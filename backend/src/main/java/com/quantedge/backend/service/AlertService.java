package com.quantedge.backend.service;

import java.util.List;
import java.util.UUID;

import com.quantedge.backend.aop.Auditable;
import com.quantedge.backend.cache.ActiveAlertsCache;
import com.quantedge.backend.dto.request.CreateAlertRequest;
import com.quantedge.backend.dto.request.UpdateAlertRequest;
import com.quantedge.backend.dto.response.AlertResponse;
import com.quantedge.backend.entity.Alert;
import com.quantedge.backend.entity.Company;
import com.quantedge.backend.entity.User;
import com.quantedge.backend.enums.AlertStatus;
import com.quantedge.backend.exception.AlertLimitExceededException;
import com.quantedge.backend.exception.AlertNotFoundException;
import com.quantedge.backend.exception.CompanyNotFoundException;
import com.quantedge.backend.mapper.AlertMapper;
import com.quantedge.backend.repository.AlertRepository;
import com.quantedge.backend.repository.CompanyRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** CRUD for the authenticated user's own alerts. Evaluation lives in {@link AlertEvaluationService}. */
@Service
@RequiredArgsConstructor
public class AlertService {

    private final AlertRepository alertRepository;
    private final CompanyRepository companyRepository;
    private final AlertMapper alertMapper;
    private final ActiveAlertsCache activeAlertsCache;

    @Value("${quantedge.alerts.max-per-user:20}")
    private int maxAlertsPerUser;

    @Value("${quantedge.alerts.default-cooldown-seconds:3600}")
    private int defaultCooldownSeconds;

    public List<AlertResponse> list(User user) {
        return alertRepository.findByUserOrderByCreatedAtDesc(user).stream()
                .map(alertMapper::toResponse)
                .toList();
    }

    @Auditable(action = "ALERT_CREATE", entityType = "ALERT", entityId = "#result.id()")
    @Transactional
    public AlertResponse create(User user, CreateAlertRequest request) {
        long activeCount = alertRepository.countByUserAndStatus(user, AlertStatus.ACTIVE);
        if (activeCount >= maxAlertsPerUser) {
            throw new AlertLimitExceededException(
                    "You may have at most " + maxAlertsPerUser + " active alerts at a time");
        }

        Company company = findCompany(request.getSymbol());
        Alert alert = Alert.builder()
                .user(user)
                .company(company)
                .conditionType(request.getConditionType())
                .threshold(request.getThreshold())
                .cooldownSeconds(
                        request.getCooldownSeconds() != null ? request.getCooldownSeconds() : defaultCooldownSeconds)
                .status(AlertStatus.ACTIVE)
                .build();
        alert = alertRepository.save(alert);
        activeAlertsCache.evict(company.getSymbol());
        return alertMapper.toResponse(alert);
    }

    @Auditable(action = "ALERT_UPDATE", entityType = "ALERT", entityId = "#alertId")
    @Transactional
    public AlertResponse update(User user, UUID alertId, UpdateAlertRequest request) {
        Alert alert = findOwned(user, alertId);

        if (request.getConditionType() != null) {
            alert.setConditionType(request.getConditionType());
        }
        if (request.getThreshold() != null) {
            alert.setThreshold(request.getThreshold());
        }
        if (request.getCooldownSeconds() != null) {
            alert.setCooldownSeconds(request.getCooldownSeconds());
        }
        if (request.getStatus() != null) {
            alert.setStatus(request.getStatus());
        }

        alert = alertRepository.save(alert);
        activeAlertsCache.evict(alert.getCompany().getSymbol());
        return alertMapper.toResponse(alert);
    }

    @Auditable(action = "ALERT_DELETE", entityType = "ALERT", entityId = "#alertId")
    @Transactional
    public void delete(User user, UUID alertId) {
        Alert alert = findOwned(user, alertId);
        alertRepository.delete(alert);
        activeAlertsCache.evict(alert.getCompany().getSymbol());
    }

    private Alert findOwned(User user, UUID alertId) {
        return alertRepository
                .findByIdAndUser(alertId, user)
                .orElseThrow(() -> new AlertNotFoundException("Alert not found: " + alertId));
    }

    private Company findCompany(String symbol) {
        return companyRepository
                .findBySymbol(symbol)
                .orElseThrow(() -> new CompanyNotFoundException("Unknown symbol: " + symbol));
    }
}
