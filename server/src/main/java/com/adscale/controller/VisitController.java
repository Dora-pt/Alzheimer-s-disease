package com.adscale.controller;

import com.adscale.common.ApiResponse;
import com.adscale.common.BusinessException;
import com.adscale.dto.VisitRequest;
import com.adscale.entity.Visit;
import com.adscale.security.SecurityUtils;
import com.adscale.service.VisitService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@RestController
@RequestMapping("/api/v1")
@RequiredArgsConstructor
public class VisitController {

    private final VisitService visitService;

    @PostMapping("/subjects/{subjectId}/visits")
    public ApiResponse<Visit> create(@PathVariable String subjectId, @Valid @RequestBody VisitRequest req) {
        return ApiResponse.ok(visitService.create(subjectId, req));
    }

    @GetMapping("/subjects/{subjectId}/visits")
    public ApiResponse<List<Visit>> list(@PathVariable String subjectId) {
        return ApiResponse.ok(visitService.list(subjectId));
    }

    @GetMapping("/visits/{id}")
    public ApiResponse<Visit> get(@PathVariable String id) {
        return ApiResponse.ok(visitService.get(id));
    }

    @PutMapping("/visits/{id}")
    public ApiResponse<Visit> update(@PathVariable String id, @Valid @RequestBody VisitRequest req) {
        return ApiResponse.ok(visitService.update(id, req));
    }

    @PostMapping("/visits/{id}/lock")
    public ApiResponse<Visit> lock(@PathVariable String id) {
        if (!SecurityUtils.hasRole("ADMIN")) {
            throw BusinessException.accessDenied();
        }
        return ApiResponse.ok(visitService.lock(id));
    }
}
