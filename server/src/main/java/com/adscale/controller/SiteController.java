package com.adscale.controller;

import com.adscale.common.ApiResponse;
import com.adscale.common.BusinessException;
import com.adscale.dto.SiteCreateRequest;
import com.adscale.dto.SiteOption;
import com.adscale.dto.SiteStatusRequest;
import com.adscale.entity.Site;
import com.adscale.security.SecurityUtils;
import com.adscale.service.SiteService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@RestController
@RequestMapping("/api/v1/sites")
@RequiredArgsConstructor
public class SiteController {

    private final SiteService siteService;

    @GetMapping("/options")
    public ApiResponse<List<SiteOption>> options() {
        return ApiResponse.ok(siteService.activeOptions());
    }

    @GetMapping
    public ApiResponse<List<Site>> list() {
        requireAdmin();
        return ApiResponse.ok(siteService.list());
    }

    @PostMapping
    public ApiResponse<Site> create(@Valid @RequestBody SiteCreateRequest req) {
        requireAdmin();
        return ApiResponse.ok(siteService.create(req));
    }

    @PatchMapping("/{id}/status")
    public ApiResponse<Site> updateStatus(@PathVariable String id, @Valid @RequestBody SiteStatusRequest req) {
        requireAdmin();
        return ApiResponse.ok(siteService.updateStatus(id, req));
    }

    @PatchMapping("/{id}/register-code")
    public ApiResponse<Site> resetRegisterCode(@PathVariable String id) {
        requireAdmin();
        return ApiResponse.ok(siteService.resetRegisterCode(id));
    }

    private static void requireAdmin() {
        if (!SecurityUtils.hasRole("ADMIN")) {
            throw BusinessException.accessDenied();
        }
    }
}
