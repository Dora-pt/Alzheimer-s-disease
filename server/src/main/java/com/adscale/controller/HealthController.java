package com.adscale.controller;

import com.adscale.common.ApiResponse;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

import java.time.Instant;
import java.util.Map;

/**
 * 健康检查：前端断网提示（R5-04）与部署探活；返回 API/服务端版本供客户端比对（TD-009）。
 */
@RestController
public class HealthController {

    @Value("${app.version:0.0.1}")
    private String serverVersion;

    @GetMapping("/api/v1/health")
    public ApiResponse<Map<String, Object>> health() {
        return ApiResponse.ok(Map.of(
                "status", "UP",
                "apiVersion", "v1",
                "serverVersion", serverVersion,
                "timestamp", Instant.now().toString()
        ));
    }
}
