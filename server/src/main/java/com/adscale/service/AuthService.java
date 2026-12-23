package com.adscale.service;

import com.adscale.common.BusinessException;
import com.adscale.dto.ChangePasswordRequest;
import com.adscale.dto.MeResponse;
import com.adscale.dto.RegisterRequest;
import com.adscale.dto.RegisterResponse;
import com.adscale.entity.Site;
import com.adscale.entity.SysUser;
import com.adscale.mapper.SysUserMapper;
import com.adscale.security.SecurityUtils;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * 医院医护账号注册：仅创建 ASSESSOR 账号，不自动登录，不开放 ADMIN；账号必须归属一个启用中的中心。
 * 注册必须携带服务端配置的医院注册码（APP_AUTH_REGISTER_CODE），未配置时关闭自助注册。
 */
@Service
@RequiredArgsConstructor
public class AuthService {

    private static final String DEFAULT_ROLE_CODE = "ASSESSOR";

    private final SysUserMapper sysUserMapper;
    private final PasswordEncoder passwordEncoder;
    private final SiteService siteService;
    private final AuditService auditService;

    @Value("${app.auth.register-code:}")
    private String expectedRegisterCode = "";

    @Transactional
    public RegisterResponse register(RegisterRequest request) {
        verifyRegisterCode(request.getRegisterCode());
        String username = request.getUsername().trim();
        String rawSiteCode = request.getSiteCode();
        if (rawSiteCode == null || rawSiteCode.isBlank()) {
            throw BusinessException.badRequest("SITE_REQUIRED", "请选择所属中心");
        }
        String siteCode = rawSiteCode.trim().toUpperCase(Locale.ROOT);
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

    public Site siteOf(String siteId) {
        return siteService.siteOf(siteId);
    }

    public MeResponse me() {
        SysUser user = currentUser();
        Site site = siteService.siteOf(user.getSiteId());
        List<String> roles = sysUserMapper.selectRoleCodes(user.getId());
        return new MeResponse(
                user.getId(),
                user.getUsername(),
                user.getRealName(),
                roles,
                user.getSiteId(),
                site == null ? null : site.getSiteCode(),
                site == null ? null : site.getSiteName(),
                user.getLastLoginAt());
    }

    @Transactional
    public void changePassword(ChangePasswordRequest request) {
        SysUser user = currentUser();
        if (!passwordEncoder.matches(request.getOldPassword(), user.getPasswordHash())) {
            throw BusinessException.badRequest("PASSWORD_INCORRECT", "原密码不正确");
        }
        if (passwordEncoder.matches(request.getNewPassword(), user.getPasswordHash())) {
            throw BusinessException.badRequest("PASSWORD_UNCHANGED", "新密码不能与原密码相同");
        }
        SysUser patch = new SysUser();
        patch.setId(user.getId());
        patch.setPasswordHash(passwordEncoder.encode(request.getNewPassword()));
        sysUserMapper.updateById(patch);
        auditService.recordAccount("sys_user", user.getId(), "CHANGE_PASSWORD", null,
                Map.of("username", user.getUsername()));
    }

    private SysUser currentUser() {
        String username = SecurityUtils.currentUsername();
        SysUser user = username == null ? null : sysUserMapper.selectByUsername(username);
        if (user == null) {
            throw BusinessException.notFound("用户不存在");
        }
        return user;
    }

    private void verifyRegisterCode(String provided) {
        String expected = expectedRegisterCode == null ? "" : expectedRegisterCode.trim();
        if (expected.isEmpty()) {
            throw BusinessException.badRequest("REGISTER_DISABLED", "自助注册未开启，请联系医院管理员创建账号");
        }
        String actual = provided == null ? "" : provided.trim();
        boolean matches = actual.length() > 0 && MessageDigest.isEqual(
                actual.getBytes(StandardCharsets.UTF_8),
                expected.getBytes(StandardCharsets.UTF_8));
        if (!matches) {
            throw BusinessException.badRequest("REGISTER_CODE_INVALID", "医院注册码不正确");
        }
    }

    private static String normalizeRealName(String realName) {
        if (realName == null) {
            return null;
        }
        String trimmed = realName.trim();
        return trimmed.isEmpty() ? null : trimmed;
    }
}
