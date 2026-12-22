package com.adscale.security;

import com.adscale.entity.SysUser;
import com.adscale.mapper.SysUserMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.security.core.userdetails.User;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.security.core.userdetails.UsernameNotFoundException;
import org.springframework.stereotype.Service;

import java.time.LocalDateTime;
import java.util.List;

/**
 * 用户加载：sys_user + user_role + sys_role；仅已注册账号可登录，status≠1 视为停用。
 */
@Service
@RequiredArgsConstructor
public class UserDetailsServiceImpl implements UserDetailsService {

    private final SysUserMapper sysUserMapper;

    @Override
    public UserDetails loadUserByUsername(String username) throws UsernameNotFoundException {
        SysUser user = findByUsername(username);
        if (user == null) {
            throw new UsernameNotFoundException("用户不存在");
        }
        List<String> roles = sysUserMapper.selectRoleCodes(user.getId());
        return User.withUsername(user.getUsername())
                .password(user.getPasswordHash())
                .roles(roles.toArray(String[]::new))
                .disabled(user.getStatus() == null || user.getStatus() != 1)
                .build();
    }

    public String siteIdOf(String username) {
        SysUser user = findByUsername(username);
        return user == null ? null : user.getSiteId();
    }

    public String realNameOf(String username) {
        SysUser user = findByUsername(username);
        return user == null ? null : user.getRealName();
    }

    /** 当前用户对应的 sys_user.id（created_by / entered_by 落库用）。 */
    public String userIdOf(String username) {
        SysUser user = findByUsername(username);
        return user == null ? null : user.getId();
    }

    /** 按 sys_user.id 取显示名（realName 优先，缺省 username）。 */
    public String nameOfUserId(String userId) {
        if (userId == null || userId.isBlank()) {
            return null;
        }
        SysUser user = sysUserMapper.selectById(userId);
        if (user == null) {
            return null;
        }
        String realName = user.getRealName();
        return realName != null && !realName.isBlank() ? realName : user.getUsername();
    }

    public void recordLogin(String username) {
        SysUser user = findByUsername(username);
        if (user == null) {
            return;
        }
        SysUser patch = new SysUser();
        patch.setId(user.getId());
        patch.setLastLoginAt(LocalDateTime.now());
        sysUserMapper.updateById(patch);
    }

    private SysUser findByUsername(String username) {
        if (username == null || username.isBlank()) {
            return null;
        }
        return sysUserMapper.selectByUsername(username.trim());
    }
}
