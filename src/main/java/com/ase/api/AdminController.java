package com.ase.api;

import com.ase.application.AdminService;
import com.ase.application.AuthPrincipal;
import jakarta.validation.Valid;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

import java.util.List;
import java.util.UUID;

import static org.springframework.http.HttpStatus.FORBIDDEN;

@RestController
@RequestMapping("/api/v1/admin")
public class AdminController {

    private final AdminService adminService;

    public AdminController(AdminService adminService) {
        this.adminService = adminService;
    }

    @GetMapping("/overview")
    public AdminOverviewResponse overview(@AuthenticationPrincipal AuthPrincipal principal) {
        requireAdmin(principal);
        return adminService.overview();
    }

    @GetMapping("/providers")
    public List<AdminProviderResponse> providers(@AuthenticationPrincipal AuthPrincipal principal) {
        requireAdmin(principal);
        return adminService.providers();
    }

    @PutMapping("/providers/{provider}")
    public AdminProviderResponse updateProvider(
            @AuthenticationPrincipal AuthPrincipal principal,
            @PathVariable String provider,
            @Valid @RequestBody AdminProviderUpdateRequest request) {
        requireAdmin(principal);
        return adminService.updateProvider(provider, request);
    }

    @PostMapping("/providers/{provider}/test")
    public AdminOperationResponse testProvider(
            @AuthenticationPrincipal AuthPrincipal principal,
            @PathVariable String provider) {
        requireAdmin(principal);
        return adminService.testProvider(provider);
    }

    @GetMapping("/users")
    public List<AdminAccountResponse> users(@AuthenticationPrincipal AuthPrincipal principal) {
        requireAdmin(principal);
        return adminService.users();
    }

    @PutMapping("/users/{accountId}")
    public AdminAccountResponse updateUser(
            @AuthenticationPrincipal AuthPrincipal principal,
            @PathVariable UUID accountId,
            @Valid @RequestBody AdminAccountStatusRequest request) {
        requireAdmin(principal);
        return adminService.updateAccount(principal.accountId(), accountId, request);
    }

    @GetMapping("/projects")
    public List<AdminProjectResponse> projects(@AuthenticationPrincipal AuthPrincipal principal) {
        requireAdmin(principal);
        return adminService.projects();
    }

    private static void requireAdmin(AuthPrincipal principal) {
        if (principal == null || !principal.admin()) {
            throw new ResponseStatusException(FORBIDDEN, "Administrator access is required.");
        }
    }
}
