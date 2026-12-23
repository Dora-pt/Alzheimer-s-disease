package com.adscale.security;

import io.jsonwebtoken.Claims;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.security.Keys;
import jakarta.annotation.PostConstruct;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import javax.crypto.SecretKey;
import java.nio.charset.StandardCharsets;
import java.util.Collection;
import java.util.Date;

/**
 * JWT 生成与解析（jjwt 0.12.x API）。
 * 密钥必须经 JWT_SECRET 环境变量注入，未配置或过短时启动失败（编码规范 §7.5）。
 */
@Component
public class JwtUtil {

    private static final int MIN_SECRET_BYTES = 32;

    @Value("${jwt.secret}")
    private String secret;

    @Value("${jwt.expiration-ms}")
    private long expirationMs;

    @Value("${jwt.remember-ms:7200000}")
    private long rememberMs;

    @PostConstruct
    void validateSecret() {
        if (secret == null || secret.getBytes(StandardCharsets.UTF_8).length < MIN_SECRET_BYTES) {
            throw new IllegalStateException(
                    "JWT_SECRET 未配置或长度不足 " + MIN_SECRET_BYTES + " 字节；禁止使用默认密钥启动");
        }
    }

    private SecretKey key() {
        return Keys.hmacShaKeyFor(secret.getBytes(StandardCharsets.UTF_8));
    }

    public String generateToken(String username, Collection<String> roles, String siteId) {
        return Jwts.builder()
                .subject(username)
                .claim("roles", roles)
                .claim("siteId", siteId)
                .claim("tokenType", "access")
                .issuedAt(new Date())
                .expiration(new Date(System.currentTimeMillis() + expirationMs))
                .signWith(key())
                .compact();
    }

    /** 仅用于 HttpOnly 记住登录 Cookie 的短时凭据，不能作为访问令牌使用。 */
    public String generateRememberToken(String username, String siteId) {
        return Jwts.builder()
                .subject(username)
                .claim("siteId", siteId)
                .claim("tokenType", "remember")
                .issuedAt(new Date())
                .expiration(new Date(System.currentTimeMillis() + rememberMs))
                .signWith(key())
                .compact();
    }

    public Claims parseToken(String token) {
        return Jwts.parser()
                .verifyWith(key())
                .build()
                .parseSignedClaims(token)
                .getPayload();
    }
}
