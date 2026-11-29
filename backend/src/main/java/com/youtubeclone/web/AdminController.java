package com.youtubeclone.web;

import com.youtubeclone.security.SecurityUtils;
import com.youtubeclone.service.AdminService;
import com.youtubeclone.web.dto.AdminUserResponse;
import com.youtubeclone.web.dto.UpdateUserRolesRequest;
import jakarta.validation.Valid;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.UUID;

@RestController
@RequestMapping("/api/v1/admin")
public class AdminController {

    private final AdminService adminService;

    public AdminController(AdminService adminService) {
        this.adminService = adminService;
    }

    @GetMapping("/users")
    @PreAuthorize("hasRole('ADMIN')")
    AdminUserResponse findUser(@RequestParam String email) {
        return adminService.findByEmail(email);
    }

    @PutMapping("/users/{userId}/roles")
    @PreAuthorize("hasRole('ADMIN')")
    AdminUserResponse updateRoles(
            @PathVariable UUID userId,
            @Valid @RequestBody UpdateUserRolesRequest request
    ) {
        UUID adminId = SecurityUtils.requireCurrentUserId();
        return adminService.updateRoles(adminId, userId, request);
    }
}