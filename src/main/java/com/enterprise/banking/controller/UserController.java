package com.enterprise.banking.controller;

import com.enterprise.banking.dto.BankingDtos.*;
import com.enterprise.banking.model.User;
import com.enterprise.banking.security.BankingUserPrincipal;
import com.enterprise.banking.service.UserService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.web.PageableDefault;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

import java.util.UUID;

@RestController
@RequestMapping("/api/v1/users")
@RequiredArgsConstructor
@Tag(name = "Users", description = "User management endpoints")
@SecurityRequirement(name = "BearerAuth")
public class UserController {

    private final UserService userService;

    @GetMapping("/me")
    @Operation(summary = "Get authenticated user profile")
    public ResponseEntity<UserResponse> getMe(@AuthenticationPrincipal BankingUserPrincipal principal) {
        User user = userService.findById(principal.getId());
        return ResponseEntity.ok(mapToResponse(user));
    }

    @PatchMapping("/me")
    @Operation(summary = "Update authenticated user profile")
    public ResponseEntity<UserResponse> updateMe(
            @RequestBody java.util.Map<String, String> updates,
            @AuthenticationPrincipal BankingUserPrincipal principal) {
        User user = userService.updateProfile(
                principal.getId(),
                updates.get("firstName"),
                updates.get("lastName"),
                updates.get("phoneNumber"),
                updates.get("address"));
        return ResponseEntity.ok(mapToResponse(user));
    }

    @GetMapping("/{userId}")
    @Operation(summary = "Get user by ID (admin only)")
    @PreAuthorize("hasAnyRole('ADMIN', 'MANAGER', 'COMPLIANCE')")
    public ResponseEntity<UserResponse> getById(@PathVariable UUID userId) {
        return ResponseEntity.ok(mapToResponse(userService.findById(userId)));
    }

    @GetMapping
    @Operation(summary = "Get all users (admin only)")
    @PreAuthorize("hasAnyRole('ADMIN', 'MANAGER')")
    public ResponseEntity<Page<UserResponse>> getAll(
            @PageableDefault(size = 20, sort = "createdAt") Pageable pageable) {
        return ResponseEntity.ok(userService.findAll(pageable).map(this::mapToResponse));
    }

    @GetMapping("/pending-kyc")
    @Operation(summary = "Get users pending KYC review")
    @PreAuthorize("hasAnyRole('ADMIN', 'COMPLIANCE')")
    public ResponseEntity<Page<UserResponse>> getPendingKyc(
            @PageableDefault(size = 20) Pageable pageable) {
        return ResponseEntity.ok(userService.findPendingKyc(pageable).map(this::mapToResponse));
    }

    @GetMapping("/high-risk")
    @Operation(summary = "Get high-risk users")
    @PreAuthorize("hasAnyRole('ADMIN', 'COMPLIANCE')")
    public ResponseEntity<Page<UserResponse>> getHighRisk(
            @RequestParam(defaultValue = "0.7") Double threshold,
            @PageableDefault(size = 20) Pageable pageable) {
        return ResponseEntity.ok(userService.findHighRiskUsers(threshold, pageable).map(this::mapToResponse));
    }

    @PatchMapping("/{userId}/status")
    @Operation(summary = "Update user status")
    @PreAuthorize("hasAnyRole('ADMIN', 'COMPLIANCE')")
    public ResponseEntity<Void> updateStatus(@PathVariable UUID userId,
                                              @RequestParam User.UserStatus status) {
        userService.updateStatus(userId, status);
        return ResponseEntity.noContent().build();
    }

    @PostMapping("/{userId}/roles/{role}")
    @Operation(summary = "Add role to user")
    @PreAuthorize("hasRole('ADMIN')")
    public ResponseEntity<Void> addRole(@PathVariable UUID userId,
                                         @PathVariable User.UserRole role) {
        userService.addRole(userId, role);
        return ResponseEntity.noContent().build();
    }

    @DeleteMapping("/{userId}/roles/{role}")
    @Operation(summary = "Remove role from user")
    @PreAuthorize("hasRole('ADMIN')")
    public ResponseEntity<Void> removeRole(@PathVariable UUID userId,
                                            @PathVariable User.UserRole role) {
        userService.removeRole(userId, role);
        return ResponseEntity.noContent().build();
    }

    @DeleteMapping("/{userId}")
    @Operation(summary = "Soft delete a user")
    @PreAuthorize("hasRole('ADMIN')")
    public ResponseEntity<Void> deleteUser(@PathVariable UUID userId) {
        userService.softDelete(userId);
        return ResponseEntity.noContent().build();
    }

    private UserResponse mapToResponse(User user) {
        return UserResponse.builder()
                .id(user.getId())
                .username(user.getUsername())
                .email(user.getEmail())
                .firstName(user.getFirstName())
                .lastName(user.getLastName())
                .phoneNumber(user.getPhoneNumber())
                .status(user.getStatus())
                .kycStatus(user.getKycStatus())
                .mfaEnabled(user.isMfaEnabled())
                .roles(user.getRoles())
                .createdAt(user.getCreatedAt())
                .lastLoginAt(user.getLastLoginAt())
                .riskScore(user.getRiskScore())
                .customerSegment(user.getCustomerSegment())
                .build();
    }
}
