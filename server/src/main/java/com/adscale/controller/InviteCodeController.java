package com.adscale.controller;

import com.adscale.common.ApiResponse;
import com.adscale.dto.InviteCodeCreateRequest;
import com.adscale.dto.InviteCodeValidateRequest;
import com.adscale.entity.InviteCode;
import com.adscale.service.InviteCodeService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/v1/invite-codes")
@RequiredArgsConstructor
public class InviteCodeController {

    private final InviteCodeService inviteCodeService;

    @PostMapping
    public ApiResponse<Map<String, Object>> generate(@Valid @RequestBody InviteCodeCreateRequest req) {
        return ApiResponse.ok(inviteCodeService.generate(req));
    }

    @GetMapping
    public ApiResponse<List<InviteCode>> list(@RequestParam(required = false) String subjectId) {
        return ApiResponse.ok(inviteCodeService.list(subjectId));
    }

    @DeleteMapping("/{id}")
    public ApiResponse<Void> delete(@PathVariable String id) {
        inviteCodeService.delete(id);
        return ApiResponse.ok(null);
    }

    @PostMapping("/validate")
    public ApiResponse<Map<String, Object>> validate(@Valid @RequestBody InviteCodeValidateRequest req) {
        return ApiResponse.ok(inviteCodeService.validate(req.code()));
    }
}
