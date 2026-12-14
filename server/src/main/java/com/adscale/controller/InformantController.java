package com.adscale.controller;

import com.adscale.common.ApiResponse;
import com.adscale.dto.InformantRequest;
import com.adscale.entity.Informant;
import com.adscale.service.InformantService;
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
public class InformantController {

    private final InformantService informantService;

    @PostMapping("/subjects/{subjectId}/informants")
    public ApiResponse<Informant> create(@PathVariable String subjectId, @Valid @RequestBody InformantRequest req) {
        return ApiResponse.ok(informantService.create(subjectId, req));
    }

    @GetMapping("/subjects/{subjectId}/informants")
    public ApiResponse<List<Informant>> list(@PathVariable String subjectId) {
        return ApiResponse.ok(informantService.list(subjectId));
    }

    @PutMapping("/informants/{id}")
    public ApiResponse<Informant> update(@PathVariable String id, @Valid @RequestBody InformantRequest req) {
        return ApiResponse.ok(informantService.update(id, req));
    }
}
