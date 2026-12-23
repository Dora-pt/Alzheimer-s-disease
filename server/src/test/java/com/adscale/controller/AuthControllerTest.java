package com.adscale.controller;

import com.adscale.common.BusinessException;
import com.adscale.common.GlobalExceptionHandler;
import com.adscale.dto.MeResponse;
import com.adscale.dto.RegisterResponse;
import com.adscale.entity.Site;
import com.adscale.security.JwtUtil;
import com.adscale.security.RememberSession;
import com.adscale.security.UserDetailsServiceImpl;
import com.adscale.service.AuthService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.security.authentication.DisabledException;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import java.time.LocalDateTime;
import java.util.List;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyCollection;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class AuthControllerTest {

    private static final String SITE_ID = "00000000-0000-0000-0000-000000000001";

    private AuthenticationManager authenticationManager;
    private JwtUtil jwtUtil;
    private UserDetailsServiceImpl userDetailsService;
    private AuthService authService;
    private RememberSession rememberSession;
    private MockMvc mockMvc;

    @BeforeEach
    void setUp() {
        authenticationManager = mock(AuthenticationManager.class);
        jwtUtil = mock(JwtUtil.class);
        userDetailsService = mock(UserDetailsServiceImpl.class);
        authService = mock(AuthService.class);
        rememberSession = mock(RememberSession.class);
        mockMvc = MockMvcBuilders
                .standaloneSetup(new AuthController(authenticationManager, jwtUtil, userDetailsService, authService, rememberSession))
                .setControllerAdvice(new GlobalExceptionHandler())
                .build();
    }

    private static Site site(int status) {
        Site s = new Site();
        s.setId(SITE_ID);
        s.setSiteCode("DEMO");
        s.setSiteName("演示中心");
        s.setStatus(status);
        return s;
    }

    @Test
    void loginReturnsUnifiedSuccessEnvelope() throws Exception {
        when(authenticationManager.authenticate(any())).thenReturn(
                new UsernamePasswordAuthenticationToken("admin", null,
                        List.of(new SimpleGrantedAuthority("ROLE_ADMIN"))));
        when(userDetailsService.siteIdOf("admin")).thenReturn(SITE_ID);
        when(userDetailsService.realNameOf("admin")).thenReturn("管理员");
        when(authService.siteOf(SITE_ID)).thenReturn(site(1));
        when(jwtUtil.generateToken(eq("admin"), anyCollection(), eq(SITE_ID))).thenReturn("jwt-token");

        mockMvc.perform(post("/api/v1/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"username\":\"admin\",\"password\":\"admin123\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value("OK"))
                .andExpect(jsonPath("$.data.token").value("jwt-token"))
                .andExpect(jsonPath("$.data.username").value("admin"))
                .andExpect(jsonPath("$.data.realName").value("管理员"))
                .andExpect(jsonPath("$.data.roles[0]").value("ADMIN"))
                .andExpect(jsonPath("$.data.siteId").value(SITE_ID))
                .andExpect(jsonPath("$.data.siteCode").value("DEMO"))
                .andExpect(jsonPath("$.data.siteName").value("演示中心"));
    }

    @Test
    void loginWithMatchingSiteCodeSucceeds() throws Exception {
        when(authenticationManager.authenticate(any())).thenReturn(
                new UsernamePasswordAuthenticationToken("assessor", null,
                        List.of(new SimpleGrantedAuthority("ROLE_ASSESSOR"))));
        when(userDetailsService.siteIdOf("assessor")).thenReturn(SITE_ID);
        when(userDetailsService.realNameOf("assessor")).thenReturn("评估员");
        when(authService.siteOf(SITE_ID)).thenReturn(site(1));
        when(jwtUtil.generateToken(eq("assessor"), anyCollection(), eq(SITE_ID))).thenReturn("jwt-token");

        mockMvc.perform(post("/api/v1/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"username\":\"assessor\",\"password\":\"assessor123\",\"siteCode\":\"demo\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.siteCode").value("DEMO"));
    }

    @Test
    void loginWithMismatchedSiteCodeYields401() throws Exception {
        when(authenticationManager.authenticate(any())).thenReturn(
                new UsernamePasswordAuthenticationToken("assessor", null,
                        List.of(new SimpleGrantedAuthority("ROLE_ASSESSOR"))));
        when(userDetailsService.siteIdOf("assessor")).thenReturn(SITE_ID);
        when(authService.siteOf(SITE_ID)).thenReturn(site(1));

        mockMvc.perform(post("/api/v1/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"username\":\"assessor\",\"password\":\"assessor123\",\"siteCode\":\"OTHER\"}"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("AUTH_SITE_MISMATCH"));
    }

    @Test
    void loginWithDisabledSiteYields401() throws Exception {
        when(authenticationManager.authenticate(any())).thenReturn(
                new UsernamePasswordAuthenticationToken("admin", null,
                        List.of(new SimpleGrantedAuthority("ROLE_ADMIN"))));
        when(userDetailsService.siteIdOf("admin")).thenReturn(SITE_ID);
        when(authService.siteOf(SITE_ID)).thenReturn(site(0));

        mockMvc.perform(post("/api/v1/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"username\":\"admin\",\"password\":\"admin123\"}"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("AUTH_BAD_CREDENTIALS"));
    }

    @Test
    void badCredentialsYield401WithStableCode() throws Exception {
        when(authenticationManager.authenticate(any()))
                .thenThrow(new BadCredentialsException("bad credentials"));

        mockMvc.perform(post("/api/v1/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"username\":\"admin\",\"password\":\"wrong\"}"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("AUTH_BAD_CREDENTIALS"));
    }

    @Test
    void disabledAccountYields401WithSameCode() throws Exception {
        when(authenticationManager.authenticate(any()))
                .thenThrow(new DisabledException("disabled"));

        mockMvc.perform(post("/api/v1/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"username\":\"admin\",\"password\":\"admin123\"}"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("AUTH_BAD_CREDENTIALS"));
    }

    @Test
    void blankCredentialsYield400WithFieldErrors() throws Exception {
        mockMvc.perform(post("/api/v1/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"username\":\"\",\"password\":\"\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"))
                .andExpect(jsonPath("$.fieldErrors.length()").value(2));
    }

    @Test
    void registerReturnsProfileWithoutToken() throws Exception {
        when(authService.register(any()))
                .thenReturn(new RegisterResponse("user-1", "nurse01", "张护士", SITE_ID));

        mockMvc.perform(post("/api/v1/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"username\":\"nurse01\",\"password\":\"pass1234\",\"realName\":\"张护士\",\"siteCode\":\"DEMO\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value("OK"))
                .andExpect(jsonPath("$.data.id").value("user-1"))
                .andExpect(jsonPath("$.data.username").value("nurse01"))
                .andExpect(jsonPath("$.data.realName").value("张护士"))
                .andExpect(jsonPath("$.data.siteId").value(SITE_ID))
                .andExpect(jsonPath("$.data.token").doesNotExist());
    }

    @Test
    void registerMissingSiteCodeYields400WithFieldError() throws Exception {
        mockMvc.perform(post("/api/v1/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"username\":\"nurse01\",\"password\":\"pass1234\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"))
                .andExpect(jsonPath("$.fieldErrors[0].field").value("siteCode"));
    }

    @Test
    void duplicateUsernameYields400WithStableCode() throws Exception {
        when(authService.register(any()))
                .thenThrow(BusinessException.badRequest("USERNAME_EXISTS", "用户名已被注册"));

        mockMvc.perform(post("/api/v1/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"username\":\"nurse01\",\"password\":\"pass1234\",\"siteCode\":\"DEMO\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("USERNAME_EXISTS"));
    }

    @Test
    void weakPasswordYields400WithFieldError() throws Exception {
        mockMvc.perform(post("/api/v1/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"username\":\"nurse01\",\"password\":\"1234567\",\"siteCode\":\"DEMO\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"))
                .andExpect(jsonPath("$.fieldErrors[0].field").value("password"));
    }

    @Test
    void invalidUsernameYields400WithFieldError() throws Exception {
        mockMvc.perform(post("/api/v1/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"username\":\"a b\",\"password\":\"pass1234\",\"siteCode\":\"DEMO\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"))
                .andExpect(jsonPath("$.fieldErrors[0].field").value("username"));
    }

    @Test
    void meReturnsCurrentUserProfile() throws Exception {
        when(authService.me()).thenReturn(new MeResponse(
                "user-1", "nurse01", "张护士", List.of("ASSESSOR"),
                SITE_ID, "DEMO", "演示中心", LocalDateTime.of(2026, 12, 22, 9, 30)));

        mockMvc.perform(get("/api/v1/auth/me"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value("OK"))
                .andExpect(jsonPath("$.data.id").value("user-1"))
                .andExpect(jsonPath("$.data.username").value("nurse01"))
                .andExpect(jsonPath("$.data.realName").value("张护士"))
                .andExpect(jsonPath("$.data.roles[0]").value("ASSESSOR"))
                .andExpect(jsonPath("$.data.siteId").value(SITE_ID))
                .andExpect(jsonPath("$.data.siteCode").value("DEMO"))
                .andExpect(jsonPath("$.data.siteName").value("演示中心"))
                .andExpect(jsonPath("$.data.lastLoginAt").exists());
    }

    @Test
    void changePasswordReturnsOk() throws Exception {
        mockMvc.perform(post("/api/v1/auth/change-password")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"oldPassword\":\"pass1234\",\"newPassword\":\"newpass123\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value("OK"));
    }

    @Test
    void changePasswordWrongOldYields400WithStableCode() throws Exception {
        doThrow(BusinessException.badRequest("PASSWORD_INCORRECT", "原密码不正确"))
                .when(authService).changePassword(any());

        mockMvc.perform(post("/api/v1/auth/change-password")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"oldPassword\":\"wrong123\",\"newPassword\":\"newpass123\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("PASSWORD_INCORRECT"));
    }

    @Test
    void changePasswordWeakNewYields400WithFieldError() throws Exception {
        mockMvc.perform(post("/api/v1/auth/change-password")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"oldPassword\":\"pass1234\",\"newPassword\":\"1234567\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"))
                .andExpect(jsonPath("$.fieldErrors[0].field").value("newPassword"));
    }
}
