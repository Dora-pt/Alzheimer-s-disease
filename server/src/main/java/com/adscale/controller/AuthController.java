package com.adscale.controller;

import com.adscale.common.ApiResponse;
import com.adscale.common.BusinessException;
import com.adscale.dto.ChangePasswordRequest;
import com.adscale.dto.LoginRequest;
import com.adscale.dto.LoginResponse;
import com.adscale.dto.MeResponse;
import com.adscale.dto.RegisterRequest;
import com.adscale.dto.RegisterResponse;
import com.adscale.entity.Site;
import com.adscale.security.JwtUtil;
import com.adscale.security.RememberSession;
import com.adscale.security.UserDetailsServiceImpl;
import com.adscale.service.AuthService;
import io.jsonwebtoken.Claims;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.util.StringUtils;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/**
 * 认证：注册 / 登录 / 短时免登录恢复 / 退出 / 当前用户 / 修改密码。
 */
@RestController
@RequestMapping("/api/v1/auth")
@RequiredArgsConstructor
public class AuthController {

    private final AuthenticationManager authenticationManager;
    private final JwtUtil jwtUtil;
    private final UserDetailsServiceImpl userDetailsService;
    private final AuthService authService;
    private final RememberSession rememberSession;

    @PostMapping("/register")
    public ApiResponse<RegisterResponse> register(@Valid @RequestBody RegisterRequest request) {
        return ApiResponse.ok(authService.register(request));
    }

    @PostMapping("/login")
    public ApiResponse<LoginResponse> login(HttpServletRequest servletRequest,
                                            HttpServletResponse servletResponse,
                                            @Valid @RequestBody LoginRequest request) {
        Authentication auth = authenticationManager.authenticate(
                new UsernamePasswordAuthenticationToken(request.getUsername(), request.getPassword()));

        String username = auth.getName();
        List<String> roles = auth.getAuthorities().stream()
                .map(GrantedAuthority::getAuthority)
                .map(a -> a.replace("ROLE_", ""))
                .toList();
        String siteId = userDetailsService.siteIdOf(username);
        Site site = authService.siteOf(siteId);
        if (site == null || site.getStatus() == null || site.getStatus() != 1) {
            throw BusinessException.unauthorized("AUTH_BAD_CREDENTIALS", "用户名或密码错误");
        }
        if (StringUtils.hasText(request.getSiteCode())
                && !site.getSiteCode().equalsIgnoreCase(request.getSiteCode().trim())) {
            throw BusinessException.unauthorized("AUTH_SITE_MISMATCH", "该账号不属于所选医院，请确认医院或账号后重试");
        }
        String realName = userDetailsService.realNameOf(username);
        userDetailsService.recordLogin(username);

        String token = jwtUtil.generateToken(username, roles, siteId);
        rememberSession.issue(servletRequest, servletResponse, jwtUtil.generateRememberToken(username, siteId));
        return ApiResponse.ok(new LoginResponse(token, username, realName, roles, siteId,
                site.getSiteCode(), site.getSiteName()));
    }

    /**
     * 短时免登录恢复：凭 HttpOnly 记住登录 Cookie 换发新访问令牌；无 Cookie 返回空，
     * Cookie 无效或过期返回 401 提示重新登录。
     */
    @PostMapping("/restore")
    public ApiResponse<LoginResponse> restore(HttpServletRequest servletRequest,
                                              HttpServletResponse servletResponse) {
        String remember = rememberSession.read(servletRequest);
        if (!StringUtils.hasText(remember)) {
            return ApiResponse.ok(null);
        }
        String username;
        try {
            Claims claims = jwtUtil.parseToken(remember);
            if (!"remember".equals(claims.get("tokenType", String.class))
                    || !StringUtils.hasText(claims.getSubject())) {
                throw new IllegalArgumentException("invalid remember token");
            }
            username = claims.getSubject();
        } catch (Exception e) {
            rememberSession.clear(servletRequest, servletResponse);
            throw BusinessException.unauthorized("AUTH_UNAUTHORIZED", "登录状态已过期，请重新登录");
        }
        UserDetails details;
        try {
            details = userDetailsService.loadUserByUsername(username);
        } catch (Exception e) {
            rememberSession.clear(servletRequest, servletResponse);
            throw BusinessException.unauthorized("AUTH_UNAUTHORIZED", "登录状态已过期，请重新登录");
        }
        if (details == null || !details.isEnabled()) {
            rememberSession.clear(servletRequest, servletResponse);
            throw BusinessException.unauthorized("AUTH_UNAUTHORIZED", "登录状态已过期，请重新登录");
        }
        List<String> roles = details.getAuthorities().stream()
                .map(GrantedAuthority::getAuthority)
                .map(a -> a.replace("ROLE_", ""))
                .toList();
        String siteId = userDetailsService.siteIdOf(username);
        Site site = authService.siteOf(siteId);
        if (site == null || site.getStatus() == null || site.getStatus() != 1) {
            rememberSession.clear(servletRequest, servletResponse);
            throw BusinessException.unauthorized("AUTH_UNAUTHORIZED", "登录状态已过期，请重新登录");
        }
        String realName = userDetailsService.realNameOf(username);
        String token = jwtUtil.generateToken(username, roles, siteId);
        rememberSession.issue(servletRequest, servletResponse, jwtUtil.generateRememberToken(username, siteId));
        return ApiResponse.ok(new LoginResponse(token, username, realName, roles, siteId,
                site.getSiteCode(), site.getSiteName()));
    }

    @PostMapping("/logout")
    public ApiResponse<Void> logout(HttpServletRequest servletRequest,
                                    HttpServletResponse servletResponse) {
        rememberSession.clear(servletRequest, servletResponse);
        return ApiResponse.ok(null);
    }

    @GetMapping("/me")
    public ApiResponse<MeResponse> me() {
        return ApiResponse.ok(authService.me());
    }

    @PostMapping("/change-password")
    public ApiResponse<Void> changePassword(@Valid @RequestBody ChangePasswordRequest request) {
        authService.changePassword(request);
        return ApiResponse.ok(null);
    }
}
