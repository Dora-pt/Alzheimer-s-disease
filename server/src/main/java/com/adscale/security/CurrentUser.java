package com.adscale.security;

import java.util.List;

/**
 * 当前登录用户上下文（由 JwtAuthFilter 从 JWT 解析写入 SecurityContext 的 principal）。
 * 与登录流程的 UserDetails 不同：这里是 JWT 解析结果，含 siteId 用于机构隔离。
 */
public record CurrentUser(String username, String siteId, List<String> roles) {

    public boolean hasRole(String role) {
        return roles != null && roles.contains(role);
    }
}
