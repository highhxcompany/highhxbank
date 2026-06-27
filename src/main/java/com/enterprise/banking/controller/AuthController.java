package com.enterprise.banking.controller;

import com.enterprise.banking.dto.BankingDtos.*;
import com.enterprise.banking.model.User;
import com.enterprise.banking.service.SecurityService;
import com.enterprise.banking.service.UserService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

import com.enterprise.banking.security.BankingUserPrincipal;

@RestController
@RequestMapping("/api/v1/auth")
@RequiredArgsConstructor
@Tag(name = "Authentication", description = "Authentication and authorization endpoints")
public class AuthController {

    private final SecurityService securityService;
    private final UserService userService;

    @PostMapping("/login")
    @Operation(summary = "Authenticate user and get JWT tokens")
    public ResponseEntity<AuthResponse> login(@Valid @RequestBody LoginRequest request,
                                               HttpServletRequest httpRequest) {
        String ipAddress = extractIp(httpRequest);
        SecurityService.AuthResult result = securityService.authenticate(
                request.getUsername(), request.getPassword(), request.getMfaCode(),
                ipAddress, request.getDeviceFingerprint());

        User user = result.user();
        AuthResponse response = AuthResponse.builder()
                .accessToken(result.accessToken())
                .refreshToken(result.refreshToken())
                .expiresIn(result.expiresIn())
                .tokenType("Bearer")
                .user(UserSummary.builder()
                        .id(user.getId())
                        .username(user.getUsername())
                        .email(user.getEmail())
                        .status(user.getStatus())
                        .roles(user.getRoles())
                        .build())
                .build();

        return ResponseEntity.ok(response);
    }

    @PostMapping("/register")
    @Operation(summary = "Register a new user")
    @ResponseStatus(HttpStatus.CREATED)
    public ResponseEntity<UserResponse> register(@Valid @RequestBody RegisterRequest request) {
        User user = userService.register(
                request.getUsername(), request.getEmail(), request.getPassword(),
                request.getFirstName(), request.getLastName(),
                request.getPhoneNumber(), request.getNationalId());

        return ResponseEntity.status(HttpStatus.CREATED).body(mapToUserResponse(user));
    }

    @PostMapping("/refresh")
    @Operation(summary = "Refresh access token using refresh token")
    public ResponseEntity<AuthResponse> refresh(@Valid @RequestBody RefreshTokenRequest request,
                                                 HttpServletRequest httpRequest) {
        SecurityService.AuthResult result = securityService.refreshToken(
                request.getRefreshToken(), extractIp(httpRequest));

        User user = result.user();
        return ResponseEntity.ok(AuthResponse.builder()
                .accessToken(result.accessToken())
                .refreshToken(result.refreshToken())
                .expiresIn(result.expiresIn())
                .tokenType("Bearer")
                .user(UserSummary.builder()
                        .id(user.getId())
                        .username(user.getUsername())
                        .email(user.getEmail())
                        .status(user.getStatus())
                        .roles(user.getRoles())
                        .build())
                .build());
    }

    @PostMapping("/logout")
    @Operation(summary = "Logout and invalidate refresh token")
    public ResponseEntity<Void> logout(@Valid @RequestBody RefreshTokenRequest request,
                                        @AuthenticationPrincipal BankingUserPrincipal principal) {
        securityService.logout(request.getRefreshToken(), principal.getId());
        return ResponseEntity.noContent().build();
    }

    @PostMapping("/change-password")
    @Operation(summary = "Change user password")
    public ResponseEntity<Void> changePassword(@Valid @RequestBody ChangePasswordRequest request,
                                                @AuthenticationPrincipal BankingUserPrincipal principal) {
        securityService.changePassword(principal.getId(), request.getCurrentPassword(), request.getNewPassword());
        return ResponseEntity.noContent().build();
    }

    @PostMapping("/mfa/setup")
    @Operation(summary = "Setup MFA - returns TOTP secret and QR code URI")
    public ResponseEntity<SecurityService.MfaSetupResult> setupMfa(
            @AuthenticationPrincipal BankingUserPrincipal principal) {
        return ResponseEntity.ok(securityService.setupMfa(principal.getId()));
    }

    @PostMapping("/mfa/enable")
    @Operation(summary = "Enable MFA after verifying TOTP code")
    public ResponseEntity<Void> enableMfa(@Valid @RequestBody MfaVerifyRequest request,
                                           @AuthenticationPrincipal BankingUserPrincipal principal) {
        securityService.enableMfa(principal.getId(), request.getCode());
        return ResponseEntity.noContent().build();
    }

    private String extractIp(HttpServletRequest request) {
        String xff = request.getHeader("X-Forwarded-For");
        return xff != null ? xff.split(",")[0].trim() : request.getRemoteAddr();
    }

    private UserResponse mapToUserResponse(User user) {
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
                .build();
    }
}
