package com.adscale.service;

import com.adscale.common.BusinessException;
import com.adscale.dto.ChangePasswordRequest;
import com.adscale.dto.MeResponse;
import com.adscale.dto.RegisterRequest;
import com.adscale.dto.RegisterResponse;
import com.adscale.entity.Site;
import com.adscale.entity.SysUser;
import com.adscale.mapper.SysUserMapper;
import com.adscale.security.CurrentUser;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class AuthServiceTest {

    private SysUserMapper mapper;
    private PasswordEncoder encoder;
    private SiteService siteService;
    private AuditService auditService;
    private AuthService service;

    @BeforeEach
    void setUp() {
        mapper = mock(SysUserMapper.class);
        encoder = new BCryptPasswordEncoder();
        siteService = mock(SiteService.class);
        auditService = mock(AuditService.class);
        service = new AuthService(mapper, encoder, siteService, auditService);
        when(mapper.selectActiveSiteIdByCode("DEMO")).thenReturn("site-demo");
        when(siteService.siteOf("site-demo")).thenReturn(site("HOSP-CODE"));
    }

    private static Site site(String registerCode) {
        Site s = new Site();
        s.setId("site-demo");
        s.setSiteCode("DEMO");
        s.setSiteName("演示中心");
        s.setRegisterCode(registerCode);
        s.setStatus(1);
        return s;
    }

    @AfterEach
    void tearDown() {
        SecurityContextHolder.clearContext();
    }

    private static RegisterRequest request(String username, String password) {
        RegisterRequest r = new RegisterRequest();
        r.setUsername(username);
        r.setPassword(password);
        r.setSiteCode("demo");
        r.setRegisterCode("HOSP-CODE");
        return r;
    }

    private static SysUser user(String id, String username, String hash) {
        SysUser u = new SysUser();
        u.setId(id);
        u.setUsername(username);
        u.setPasswordHash(hash);
        u.setRealName("张护士");
        u.setSiteId("site-demo");
        u.setStatus(1);
        return u;
    }

    private static void loginAs(String username) {
        CurrentUser cu = new CurrentUser(username, "site-demo", List.of("ASSESSOR"));
        SecurityContextHolder.getContext().setAuthentication(
                new UsernamePasswordAuthenticationToken(cu, null, List.of()));
    }

    private void stubInsertAssignsId() {
        doAnswer(invocation -> {
            ((SysUser) invocation.getArgument(0)).setId("user-1");
            return 1;
        }).when(mapper).insert(any(SysUser.class));
    }

    @Test
    void registerStoresBcryptHashAndAssessorRole() {
        when(mapper.selectActiveSiteIdByCode("DEMO")).thenReturn("site-demo");
        when(mapper.selectRoleIdByCode("ASSESSOR")).thenReturn("role-assessor");
        when(siteService.siteOf("site-demo")).thenReturn(site("HOSP-CODE"));
        stubInsertAssignsId();

        RegisterRequest req = request("nurse01", "pass1234");
        req.setRealName(" 张护士 ");
        req.setSiteCode(" demo ");
        RegisterResponse res = service.register(req);

        ArgumentCaptor<SysUser> captor = ArgumentCaptor.forClass(SysUser.class);
        verify(mapper).insert(captor.capture());
        SysUser saved = captor.getValue();
        assertThat(saved.getPasswordHash()).isNotEqualTo("pass1234");
        assertThat(encoder.matches("pass1234", saved.getPasswordHash())).isTrue();
        assertThat(saved.getRealName()).isEqualTo("张护士");
        assertThat(saved.getSiteId()).isEqualTo("site-demo");
        assertThat(saved.getStatus()).isEqualTo(1);
        verify(mapper).insertUserRole("user-1", "role-assessor");
        assertThat(res.getId()).isEqualTo("user-1");
        assertThat(res.getUsername()).isEqualTo("nurse01");
        assertThat(res.getRealName()).isEqualTo("张护士");
        assertThat(res.getSiteId()).isEqualTo("site-demo");
    }

    @Test
    void duplicateUsernameIsRejected() {
        when(mapper.selectActiveSiteIdByCode("DEMO")).thenReturn("site-demo");
        SysUser existing = new SysUser();
        existing.setUsername("nurse01");
        when(mapper.selectByUsername("nurse01")).thenReturn(existing);

        assertThatThrownBy(() -> service.register(request("nurse01", "pass1234")))
                .isInstanceOf(BusinessException.class)
                .extracting("code").isEqualTo("USERNAME_EXISTS");
        verify(mapper, never()).insert(any(SysUser.class));
    }

    @Test
    void concurrentDuplicateInsertIsRejected() {
        when(mapper.selectActiveSiteIdByCode("DEMO")).thenReturn("site-demo");
        when(mapper.selectRoleIdByCode("ASSESSOR")).thenReturn("role-assessor");
        doThrow(new DuplicateKeyException("dup")).when(mapper).insert(any(SysUser.class));

        assertThatThrownBy(() -> service.register(request("nurse01", "pass1234")))
                .isInstanceOf(BusinessException.class)
                .extracting("code").isEqualTo("USERNAME_EXISTS");
        verify(mapper, never()).insertUserRole(any(), any());
    }

    @Test
    void unknownSiteIsRejected() {
        RegisterRequest req = request("nurse01", "pass1234");
        req.setSiteCode("hosp-x");

        assertThatThrownBy(() -> service.register(req))
                .isInstanceOf(BusinessException.class)
                .extracting("code").isEqualTo("SITE_NOT_FOUND");
        verify(mapper, never()).insert(any(SysUser.class));
    }

    @Test
    void missingSiteCodeIsRejected() {
        RegisterRequest req = request("nurse01", "pass1234");
        req.setSiteCode("   ");

        assertThatThrownBy(() -> service.register(req))
                .isInstanceOf(BusinessException.class)
                .extracting("code").isEqualTo("SITE_REQUIRED");
        verify(mapper, never()).insert(any(SysUser.class));
    }

    @Test
    void wrongRegisterCodeIsRejected() {
        RegisterRequest req = request("nurse01", "pass1234");
        req.setRegisterCode("WRONG");

        assertThatThrownBy(() -> service.register(req))
                .isInstanceOf(BusinessException.class)
                .extracting("code").isEqualTo("REGISTER_CODE_INVALID");
        verify(mapper, never()).insert(any(SysUser.class));
    }

    @Test
    void missingRegisterCodeIsRejected() {
        RegisterRequest req = request("nurse01", "pass1234");
        req.setRegisterCode(null);

        assertThatThrownBy(() -> service.register(req))
                .isInstanceOf(BusinessException.class)
                .extracting("code").isEqualTo("REGISTER_CODE_INVALID");
        verify(mapper, never()).insert(any(SysUser.class));
    }

    @Test
    void registerDisabledWhenSiteCodeNotConfigured() {
        when(siteService.siteOf("site-demo")).thenReturn(site(""));

        assertThatThrownBy(() -> service.register(request("nurse01", "pass1234")))
                .isInstanceOf(BusinessException.class)
                .extracting("code").isEqualTo("REGISTER_DISABLED");
        verify(mapper, never()).insert(any(SysUser.class));
    }

    @Test
    void meReturnsProfileWithSiteAndRoles() {
        loginAs("nurse01");
        SysUser u = user("user-1", "nurse01", "hash");
        u.setLastLoginAt(LocalDateTime.of(2026, 12, 22, 9, 30));
        when(mapper.selectByUsername("nurse01")).thenReturn(u);
        when(mapper.selectRoleCodes("user-1")).thenReturn(List.of("ASSESSOR"));
        Site site = new Site();
        site.setId("site-demo");
        site.setSiteCode("DEMO");
        site.setSiteName("演示中心");
        site.setStatus(1);
        when(siteService.siteOf("site-demo")).thenReturn(site);

        MeResponse me = service.me();

        assertThat(me.id()).isEqualTo("user-1");
        assertThat(me.username()).isEqualTo("nurse01");
        assertThat(me.realName()).isEqualTo("张护士");
        assertThat(me.roles()).containsExactly("ASSESSOR");
        assertThat(me.siteId()).isEqualTo("site-demo");
        assertThat(me.siteCode()).isEqualTo("DEMO");
        assertThat(me.siteName()).isEqualTo("演示中心");
        assertThat(me.lastLoginAt()).isEqualTo(LocalDateTime.of(2026, 12, 22, 9, 30));
    }

    @Test
    void changePasswordRejectsWrongOldPassword() {
        loginAs("nurse01");
        when(mapper.selectByUsername("nurse01"))
                .thenReturn(user("user-1", "nurse01", encoder.encode("pass1234")));
        ChangePasswordRequest req = new ChangePasswordRequest();
        req.setOldPassword("wrong123");
        req.setNewPassword("newpass123");

        assertThatThrownBy(() -> service.changePassword(req))
                .isInstanceOf(BusinessException.class)
                .extracting("code").isEqualTo("PASSWORD_INCORRECT");
        verify(mapper, never()).updateById(any(SysUser.class));
    }

    @Test
    void changePasswordRejectsSamePassword() {
        loginAs("nurse01");
        when(mapper.selectByUsername("nurse01"))
                .thenReturn(user("user-1", "nurse01", encoder.encode("pass1234")));
        ChangePasswordRequest req = new ChangePasswordRequest();
        req.setOldPassword("pass1234");
        req.setNewPassword("pass1234");

        assertThatThrownBy(() -> service.changePassword(req))
                .isInstanceOf(BusinessException.class)
                .extracting("code").isEqualTo("PASSWORD_UNCHANGED");
        verify(mapper, never()).updateById(any(SysUser.class));
    }

    @Test
    void changePasswordUpdatesBcryptHashAndAudits() {
        loginAs("nurse01");
        when(mapper.selectByUsername("nurse01"))
                .thenReturn(user("user-1", "nurse01", encoder.encode("pass1234")));
        ChangePasswordRequest req = new ChangePasswordRequest();
        req.setOldPassword("pass1234");
        req.setNewPassword("newpass123");

        service.changePassword(req);

        ArgumentCaptor<SysUser> captor = ArgumentCaptor.forClass(SysUser.class);
        verify(mapper).updateById(captor.capture());
        SysUser patch = captor.getValue();
        assertThat(patch.getId()).isEqualTo("user-1");
        assertThat(patch.getPasswordHash()).isNotEqualTo("newpass123");
        assertThat(encoder.matches("newpass123", patch.getPasswordHash())).isTrue();
        verify(auditService).recordAccount("sys_user", "user-1", "CHANGE_PASSWORD", null,
                Map.of("username", "nurse01"));
    }
}
