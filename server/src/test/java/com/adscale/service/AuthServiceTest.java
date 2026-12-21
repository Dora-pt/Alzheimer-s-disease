package com.adscale.service;

import com.adscale.common.BusinessException;
import com.adscale.dto.RegisterRequest;
import com.adscale.dto.RegisterResponse;
import com.adscale.entity.SysUser;
import com.adscale.mapper.SysUserMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;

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
    private AuthService service;

    @BeforeEach
    void setUp() {
        mapper = mock(SysUserMapper.class);
        encoder = new BCryptPasswordEncoder();
        service = new AuthService(mapper, encoder);
    }

    private static RegisterRequest request(String username, String password) {
        RegisterRequest r = new RegisterRequest();
        r.setUsername(username);
        r.setPassword(password);
        return r;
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
        stubInsertAssignsId();

        RegisterRequest req = request("nurse01", "pass1234");
        req.setRealName(" 张护士 ");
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
    void blankSiteCodeDefaultsToDemo() {
        when(mapper.selectActiveSiteIdByCode("DEMO")).thenReturn("site-demo");
        when(mapper.selectRoleIdByCode("ASSESSOR")).thenReturn("role-assessor");
        stubInsertAssignsId();

        RegisterRequest req = request("nurse01", "pass1234");
        req.setSiteCode("   ");
        service.register(req);

        verify(mapper).selectActiveSiteIdByCode("DEMO");
    }
}
