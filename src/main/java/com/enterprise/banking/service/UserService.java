package com.enterprise.banking.service;

import com.enterprise.banking.exception.BusinessException;
import com.enterprise.banking.exception.ResourceNotFoundException;
import com.enterprise.banking.model.User;
import com.enterprise.banking.repository.UserRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.cache.annotation.CacheEvict;
import org.springframework.cache.annotation.Cacheable;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.Set;
import java.util.UUID;

@Service
@RequiredArgsConstructor
@Slf4j
@Transactional(readOnly = true)
public class UserService {

    private final UserRepository userRepository;
    private final PasswordEncoder passwordEncoder;
    private final AuditService auditService;

    @Transactional
    public User register(String username, String email, String password, String firstName,
                         String lastName, String phoneNumber, String nationalId) {
        if (userRepository.existsByEmailAndDeletedFalse(email)) {
            throw new BusinessException("Email already registered");
        }
        if (userRepository.existsByUsernameAndDeletedFalse(username)) {
            throw new BusinessException("Username already taken");
        }
        if (nationalId != null && userRepository.existsByNationalIdAndDeletedFalse(nationalId)) {
            throw new BusinessException("National ID already registered");
        }

        User user = User.builder()
                .username(username)
                .email(email)
                .passwordHash(passwordEncoder.encode(password))
                .firstName(firstName)
                .lastName(lastName)
                .phoneNumber(phoneNumber)
                .nationalId(nationalId)
                .status(User.UserStatus.PENDING_VERIFICATION)
                .kycStatus(User.KycStatus.NOT_STARTED)
                .roles(Set.of(User.UserRole.ROLE_CUSTOMER))
                .riskScore(0.0)
                .build();

        User saved = userRepository.save(user);
        auditService.log("USER_REGISTERED", "User", saved.getId().toString(), null, saved.getUsername());
        log.info("User registered: {}", username);
        return saved;
    }

    @Cacheable(value = "users", key = "#id")
    public User findById(UUID id) {
        return userRepository.findById(id)
                .filter(u -> !u.getDeleted())
                .orElseThrow(() -> new ResourceNotFoundException("User not found: " + id));
    }

    @Cacheable(value = "users", key = "#username")
    public User findByUsername(String username) {
        return userRepository.findByUsernameAndDeletedFalse(username)
                .orElseThrow(() -> new ResourceNotFoundException("User not found: " + username));
    }

    @Transactional
    @CacheEvict(value = "users", key = "#userId")
    public User updateProfile(UUID userId, String firstName, String lastName,
                               String phoneNumber, String address) {
        User user = findById(userId);
        if (firstName != null) user.setFirstName(firstName);
        if (lastName != null) user.setLastName(lastName);
        if (phoneNumber != null) user.setPhoneNumber(phoneNumber);
        User saved = userRepository.save(user);
        auditService.log("PROFILE_UPDATED", "User", userId.toString(), null, null);
        return saved;
    }

    @Transactional
    @CacheEvict(value = "users", key = "#userId")
    public void updateStatus(UUID userId, User.UserStatus newStatus) {
        User user = findById(userId);
        User.UserStatus oldStatus = user.getStatus();
        userRepository.updateStatus(userId, newStatus);
        auditService.log("USER_STATUS_CHANGED", "User", userId.toString(), oldStatus.name(), newStatus.name());
    }

    @Transactional
    public void addRole(UUID userId, User.UserRole role) {
        User user = findById(userId);
        user.getRoles().add(role);
        userRepository.save(user);
        auditService.log("ROLE_ADDED", "User", userId.toString(), null, role.name());
    }

    @Transactional
    public void removeRole(UUID userId, User.UserRole role) {
        User user = findById(userId);
        user.getRoles().remove(role);
        userRepository.save(user);
        auditService.log("ROLE_REMOVED", "User", userId.toString(), role.name(), null);
    }

    public Page<User> findAll(Pageable pageable) {
        return userRepository.findAll(pageable);
    }

    public Page<User> findPendingKyc(Pageable pageable) {
        return userRepository.findPendingKycReview(pageable);
    }

    public Page<User> findHighRiskUsers(Double threshold, Pageable pageable) {
        return userRepository.findHighRiskUsers(threshold, pageable);
    }

    @Transactional
    @CacheEvict(value = "users", key = "#userId")
    public void softDelete(UUID userId) {
        User user = findById(userId);
        user.setDeleted(true);
        user.setStatus(User.UserStatus.CLOSED);
        userRepository.save(user);
        auditService.log("USER_DELETED", "User", userId.toString(), null, null);
    }
}
