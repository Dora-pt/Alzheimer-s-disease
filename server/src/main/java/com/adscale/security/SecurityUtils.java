package com.adscale.security;

import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;

/**
 * 从 SecurityContext 取当前用户。业务层统一经此访问，避免直接依赖认证细节。
 */
public final class SecurityUtils {

    private SecurityUtils() {
    }

    public static CurrentUser currentUser() {
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        if (auth != null && auth.getPrincipal() instanceof CurrentUser cu) {
            return cu;
        }
        return null;
    }

    public static String currentUsername() {
        CurrentUser cu = currentUser();
        return cu == null ? null : cu.username();
    }

    public static String currentSiteId() {
        CurrentUser cu = currentUser();
        return cu == null ? null : cu.siteId();
    }

    public static boolean hasRole(String role) {
        CurrentUser cu = currentUser();
        return cu != null && cu.hasRole(role);
    }
}
