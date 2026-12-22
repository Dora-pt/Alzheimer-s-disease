package com.adscale.dto;

import java.time.LocalDateTime;
import java.util.List;

public record MeResponse(
        String id,
        String username,
        String realName,
        List<String> roles,
        String siteId,
        String siteCode,
        String siteName,
        LocalDateTime lastLoginAt
) {
}
