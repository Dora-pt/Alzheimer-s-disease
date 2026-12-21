package com.adscale.controller;

import com.adscale.common.ApiResponse;
import com.adscale.service.ScaleService;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/v1/scales")
@RequiredArgsConstructor
public class ScaleController {

    private final ScaleService scaleService;

    @GetMapping
    public ApiResponse<List<Map<String, Object>>> list() {
        return ApiResponse.ok(scaleService.list());
    }

    @GetMapping("/{scaleCode}")
    public ApiResponse<Map<String, Object>> get(@PathVariable String scaleCode,
                                                @RequestParam(required = false) String version) {
        return ApiResponse.ok(scaleService.get(scaleCode, version));
    }

    @GetMapping("/{scaleCode}/versions")
    public ApiResponse<List<String>> versions(@PathVariable String scaleCode) {
        return ApiResponse.ok(scaleService.versions(scaleCode));
    }

    @GetMapping("/{scaleCode}/norms")
    public ApiResponse<List<Object>> norms(@PathVariable String scaleCode,
                                           @RequestParam(required = false) String version) {
        return ApiResponse.ok(scaleService.norms(scaleCode, version));
    }
}
