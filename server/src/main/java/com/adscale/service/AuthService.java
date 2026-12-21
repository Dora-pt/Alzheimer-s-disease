package com.adscale.service;

import com.adscale.common.BusinessException;
import com.adscale.dto.RegisterRequest;
import com.adscale.dto.RegisterResponse;
import com.adscale.entity.SysUser;
import com.adscale.mapper.SysUserMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.Locale;

/**
 * 自助注册：仅创建 ASSESSOR 账号，不自动登录，不开放 ADMIN。
 */
@Service
@RequiredArgsConstructor
public class AuthService {

    private static final String DEFAULT_SITE_CODE = "DEMO";
    private static final String DEFAULT_ROLE_CODE = "ASSESSOR";

    private final SysUserMapper sysUserMapper;
    private final PasswordEncoder passwordEncoder;

    @Transactional
    public RegisterResponse register(RegisterRequest request) {
        String username = request.getUsername().trim();
        String siteCode = request.getSiteCode() == null || request.getSiteCode().isBlank()
                ? DEFAULT_SITE_CODE
                : request.getSiteCode().trim().toUpperCase(Locale.ROOT);
        String siteId = sysUserMapper.selectActiveSiteIdByCode(siteCode);
        if (siteId == null) {
            throw BusinessException.badRequest("SITE_NOT_FOUND", "中心编码不存在或已停用");
        }
        if (sysUserMapper.selectByUsername(username) != null) {
            throw BusinessException.badRequest("USERNAME_EXISTS", "用户名已被注册");
        }
        String roleId = sysUserMapper.selectRoleIdByCode(DEFAULT_ROLE_CODE);
        if (roleId == null) {
            throw new IllegalStateException("缺少角色种子数据：" + DEFAULT_ROLE_CODE);
        }

        SysUser user = new SysUser();
        user.setUsername(username);
        user.setPasswordHash(passwordEncoder.encode(request.getPassword()));
        user.setRealName(normalizeRealName(request.getRealName()));
        user.setSiteId(siteId);
        user.setStatus(1);
        try {
            sysUserMapper.insert(user);
        } catch (DuplicateKeyException e) {
            throw BusinessException.badRequest("USERNAME_EXISTS", "用户名已被注册");
        }
        sysUserMapper.insertUserRole(user.getId(), roleId);
        return new RegisterResponse(user.getId(), user.getUsername(), user.getRealName(), siteId);
    }

    private static String normalizeRealName(String realName) {
        if (realName == null) {
            return null;
        }
        String trimmed = realName.trim();
        return trimmed.isEmpty() ? null : trimmed;
    }
}
