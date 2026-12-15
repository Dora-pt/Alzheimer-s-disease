package com.adscale.controller;

import com.adscale.common.ApiResponse;
import com.adscale.common.BusinessException;
import com.adscale.dto.SubjectRequest;
import com.adscale.entity.Subject;
import com.adscale.security.SecurityUtils;
import com.adscale.service.SubjectService;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/subjects")
@RequiredArgsConstructor
public class SubjectController {

    private final SubjectService subjectService;

    @PostMapping
    public ApiResponse<Subject> create(@Valid @RequestBody SubjectRequest req) {
        return ApiResponse.ok(subjectService.create(req));
    }

    @GetMapping
    public ApiResponse<Page<Subject>> list(@RequestParam(defaultValue = "1") int page,
                                           @RequestParam(defaultValue = "20") int size,
                                           @RequestParam(required = false) String name,
                                           @RequestParam(required = false) String subjectNo,
                                           @RequestParam(required = false) String keyword) {
        return ApiResponse.ok(subjectService.list(page, size, name, subjectNo, keyword));
    }

    @GetMapping("/{id}")
    public ApiResponse<Subject> get(@PathVariable String id) {
        return ApiResponse.ok(subjectService.get(id));
    }

    @PutMapping("/{id}")
    public ApiResponse<Subject> update(@PathVariable String id, @Valid @RequestBody SubjectRequest req) {
        return ApiResponse.ok(subjectService.update(id, req));
    }

    @DeleteMapping("/{id}")
    public ApiResponse<Void> delete(@PathVariable String id) {
        if (!SecurityUtils.hasRole("ADMIN")) {
            throw BusinessException.accessDenied();
        }
        subjectService.delete(id);
        return ApiResponse.ok(null);
    }
}
