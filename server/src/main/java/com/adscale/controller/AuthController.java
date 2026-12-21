package com.adscale.controller;

import com.adscale.common.ApiResponse;
import com.adscale.dto.LoginRequest;
import com.adscale.dto.LoginResponse;
import com.adscale.dto.RegisterRequest;
import com.adscale.dto.RegisterResponse;
import com.adscale.security.JwtUtil;
import com.adscale.security.UserDetailsServiceImpl;
import com.adscale.service.AuthService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/**
 * 认证：注册 / 登录。
 * TODO(下一迭代): 实现 refresh（轮换）、logout、me；见《接口清单 v0.4》§1。
 */
@RestController
@RequestMapping("/api/v1/auth")
@RequiredArgsConstructor
public class AuthController {

    private final AuthenticationManager authenticationManager;
    private final JwtUtil jwtUtil;
    private final UserDetailsServiceImpl userDetailsService;
    private final AuthService authService;

    @PostMapping("/register")
    public ApiResponse<RegisterResponse> register(@Valid @RequestBody RegisterRequest request) {
        return ApiResponse.ok(authService.register(request));
    }

    @PostMapping("/login")
    public ApiResponse<LoginResponse> login(@Valid @RequestBody LoginRequest request) {
        Authentication auth = authenticationManager.authenticate(
                new UsernamePasswordAuthenticationToken(request.getUsername(), request.getPassword()));

        String username = auth.getName();
        List<String> roles = auth.getAuthorities().stream()
                .map(GrantedAuthority::getAuthority)
                .map(a -> a.replace("ROLE_", ""))
                .toList();
        String siteId = userDetailsService.siteIdOf(username);
        String realName = userDetailsService.realNameOf(username);
        userDetailsService.recordLogin(username);

        String token = jwtUtil.generateToken(username, roles, siteId);
        return ApiResponse.ok(new LoginResponse(token, username, realName, roles, siteId));
    }
}
