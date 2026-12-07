package com.adscale.security;

import io.jsonwebtoken.Claims;
import io.jsonwebtoken.ExpiredJwtException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class JwtUtilTest {

    private static final String SECRET = "test-secret-at-least-32-bytes-long-123456";
    private static final String SITE_ID = "00000000-0000-0000-0000-000000000001";

    private JwtUtil jwtUtil;

    @BeforeEach
    void setUp() {
        jwtUtil = new JwtUtil();
        ReflectionTestUtils.setField(jwtUtil, "secret", SECRET);
        ReflectionTestUtils.setField(jwtUtil, "expirationMs", 60_000L);
    }

    @Test
    void tokenCarriesSubjectRolesAndSiteId() {
        String token = jwtUtil.generateToken("admin", List.of("ADMIN"), SITE_ID);

        Claims claims = jwtUtil.parseToken(token);
        assertThat(claims.getSubject()).isEqualTo("admin");
        assertThat(claims.get("roles", List.class)).containsExactly("ADMIN");
        assertThat(claims.get("siteId", String.class)).isEqualTo(SITE_ID);
        assertThat(claims.getExpiration()).isAfter(claims.getIssuedAt());
    }

    @Test
    void expiredTokenIsRejected() {
        ReflectionTestUtils.setField(jwtUtil, "expirationMs", -1_000L);
        String token = jwtUtil.generateToken("admin", List.of("ADMIN"), SITE_ID);

        assertThatThrownBy(() -> jwtUtil.parseToken(token)).isInstanceOf(ExpiredJwtException.class);
    }

    @Test
    void missingSecretFailsStartupValidation() {
        JwtUtil missing = new JwtUtil();
        ReflectionTestUtils.setField(missing, "expirationMs", 60_000L);

        assertThatThrownBy(missing::validateSecret).isInstanceOf(IllegalStateException.class);
    }

    @Test
    void shortSecretFailsStartupValidation() {
        JwtUtil weak = new JwtUtil();
        ReflectionTestUtils.setField(weak, "secret", "too-short");
        ReflectionTestUtils.setField(weak, "expirationMs", 60_000L);

        assertThatThrownBy(weak::validateSecret)
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("JWT_SECRET");
    }
}
