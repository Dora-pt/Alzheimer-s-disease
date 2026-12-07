package com.adscale.security;

import org.springframework.security.core.userdetails.User;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.security.core.userdetails.UsernameNotFoundException;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;

import java.util.HashMap;
import java.util.Map;

/**
 * 用户加载（骨架占位：内存用户，两角色）。
 *
 * TODO(下一迭代): 接入 sys_user + user_role + sys_role 表，siteId 取 sys_user.site_id；
 *  - username -> sys_user.username
 *  - password -> sys_user.password_hash (BCrypt)
 *  - roles    -> 关联 user_role / sys_role.role_code
 */
@Service
public class UserDetailsServiceImpl implements UserDetailsService {

    /** 占位中心 ID，接入数据库后删除。 */
    public static final String DEMO_SITE_ID = "00000000-0000-0000-0000-000000000001";

    private final Map<String, UserDetails> users = new HashMap<>();
    private final Map<String, String> siteIds = new HashMap<>();

    public UserDetailsServiceImpl(PasswordEncoder encoder) {
        // 占位账号仅限本机开发，禁止部署或对外演示
        users.put("admin", User.withUsername("admin")
                .password(encoder.encode("admin123"))
                .roles("ADMIN").build());
        users.put("assessor", User.withUsername("assessor")
                .password(encoder.encode("assessor123"))
                .roles("ASSESSOR").build());
        siteIds.put("admin", DEMO_SITE_ID);
        siteIds.put("assessor", DEMO_SITE_ID);
    }

    @Override
    public UserDetails loadUserByUsername(String username) throws UsernameNotFoundException {
        UserDetails user = users.get(username);
        if (user == null) {
            throw new UsernameNotFoundException("用户不存在");
        }
        return user;
    }

    public String siteIdOf(String username) {
        return siteIds.get(username);
    }
}
