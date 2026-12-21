package com.adscale.security;

import com.adscale.entity.SysUser;
import com.adscale.mapper.SysUserMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.security.core.userdetails.UsernameNotFoundException;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class UserDetailsServiceImplTest {

    private SysUserMapper mapper;
    private UserDetailsServiceImpl service;

    @BeforeEach
    void setUp() {
        mapper = mock(SysUserMapper.class);
        service = new UserDetailsServiceImpl(mapper);
    }

    private static SysUser user(int status) {
        SysUser u = new SysUser();
        u.setId("user-1");
        u.setUsername("nurse01");
        u.setPasswordHash("$2a$10$hash");
        u.setRealName("张护士");
        u.setSiteId("site-1");
        u.setStatus(status);
        return u;
    }

    @Test
    void registeredUserLoadsPasswordAndRolesFromDatabase() {
        when(mapper.selectByUsername("nurse01")).thenReturn(user(1));
        when(mapper.selectRoleCodes("user-1")).thenReturn(List.of("ASSESSOR"));

        UserDetails details = service.loadUserByUsername("nurse01");

        assertThat(details.getUsername()).isEqualTo("nurse01");
        assertThat(details.getPassword()).isEqualTo("$2a$10$hash");
        assertThat(details.isEnabled()).isTrue();
        assertThat(details.getAuthorities().stream().map(GrantedAuthority::getAuthority).toList())
                .containsExactly("ROLE_ASSESSOR");
    }

    @Test
    void unregisteredUserIsRejected() {
        assertThatThrownBy(() -> service.loadUserByUsername("ghost"))
                .isInstanceOf(UsernameNotFoundException.class);
    }

    @Test
    void disabledUserIsNotEnabled() {
        when(mapper.selectByUsername("nurse01")).thenReturn(user(0));
        when(mapper.selectRoleCodes("user-1")).thenReturn(List.of("ASSESSOR"));

        assertThat(service.loadUserByUsername("nurse01").isEnabled()).isFalse();
    }

    @Test
    void profileLookupsReadFromDatabase() {
        when(mapper.selectByUsername("nurse01")).thenReturn(user(1));

        assertThat(service.userIdOf("nurse01")).isEqualTo("user-1");
        assertThat(service.siteIdOf("nurse01")).isEqualTo("site-1");
        assertThat(service.realNameOf("nurse01")).isEqualTo("张护士");
        assertThat(service.userIdOf("ghost")).isNull();
    }
}
