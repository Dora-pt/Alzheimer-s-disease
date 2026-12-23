package com.adscale.service;

import com.adscale.common.BusinessException;
import com.adscale.dto.SiteCreateRequest;
import com.adscale.dto.SiteOption;
import com.adscale.dto.SiteStatusRequest;
import com.adscale.entity.Site;
import com.adscale.mapper.SiteMapper;
import com.adscale.security.SecurityUtils;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import lombok.RequiredArgsConstructor;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.security.SecureRandom;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * 中心（医院）管理：管理员维护医院列表，各医院数据按中心编码隔离、账号归属单一中心。
 */
@Service
@RequiredArgsConstructor
public class SiteService {

    private static final String CODE_ALPHABET = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789";
    private static final SecureRandom RANDOM = new SecureRandom();

    private final SiteMapper siteMapper;
    private final AuditService auditService;

    public List<SiteOption> activeOptions() {
        return siteMapper.selectList(new LambdaQueryWrapper<Site>()
                        .eq(Site::getStatus, 1)
                        .orderByAsc(Site::getSiteCode))
                .stream()
                .map(s -> new SiteOption(s.getSiteCode(), s.getSiteName()))
                .toList();
    }

    public List<Site> list() {
        return siteMapper.selectList(new LambdaQueryWrapper<Site>().orderByAsc(Site::getSiteCode));
    }

    public Site siteOf(String siteId) {
        if (siteId == null || siteId.isBlank()) {
            return null;
        }
        return siteMapper.selectById(siteId);
    }

    @Transactional
    public Site create(SiteCreateRequest req) {
        String siteCode = req.getSiteCode().trim().toUpperCase(Locale.ROOT);
        String siteName = req.getSiteName().trim();
        Long exists = siteMapper.selectCount(new LambdaQueryWrapper<Site>().eq(Site::getSiteCode, siteCode));
        if (exists != null && exists > 0) {
            throw BusinessException.badRequest("SITE_CODE_EXISTS", "中心编码已存在");
        }
        Site site = new Site();
        site.setSiteCode(siteCode);
        site.setSiteName(siteName);
        site.setRegisterCode(nextRegisterCode());
        site.setStatus(1);
        try {
            siteMapper.insert(site);
        } catch (DuplicateKeyException e) {
            throw BusinessException.badRequest("SITE_CODE_EXISTS", "中心编码已存在");
        }
        auditService.recordAccount("site", site.getId(), "INSERT", null,
                Map.of("siteCode", site.getSiteCode(), "siteName", site.getSiteName()));
        return site;
    }

    @Transactional
    public Site resetRegisterCode(String id) {
        Site site = siteMapper.selectById(id);
        if (site == null) {
            throw BusinessException.notFound("中心不存在");
        }
        String oldMasked = maskRegisterCode(site.getRegisterCode());
        String next = nextRegisterCode();
        Site patch = new Site();
        patch.setId(site.getId());
        patch.setRegisterCode(next);
        siteMapper.updateById(patch);
        site.setRegisterCode(next);
        auditService.recordAccount("site", site.getId(), "RESET_CODE",
                Map.of("siteCode", site.getSiteCode(), "registerCode", oldMasked),
                Map.of("siteCode", site.getSiteCode(), "registerCode", "已重置"));
        return site;
    }

    private String nextRegisterCode() {
        for (int attempt = 0; attempt < 5; attempt++) {
            String code = randomRegisterCode();
            Long exists = siteMapper.selectCount(new LambdaQueryWrapper<Site>().eq(Site::getRegisterCode, code));
            if (exists == null || exists == 0) {
                return code;
            }
        }
        throw new IllegalStateException("生成中心注册码失败");
    }

    private static String randomRegisterCode() {
        byte[] bytes = new byte[8];
        RANDOM.nextBytes(bytes);
        StringBuilder sb = new StringBuilder("ADSCALE-");
        for (int i = 0; i < bytes.length; i++) {
            if (i == 4) {
                sb.append('-');
            }
            sb.append(CODE_ALPHABET.charAt(Math.floorMod(bytes[i], CODE_ALPHABET.length())));
        }
        return sb.toString();
    }

    private static String maskRegisterCode(String code) {
        if (code == null || code.isEmpty()) {
            return "";
        }
        return "***" + code.substring(Math.max(0, code.length() - 4));
    }

    @Transactional
    public Site updateStatus(String id, SiteStatusRequest req) {
        Site site = siteMapper.selectById(id);
        if (site == null) {
            throw BusinessException.notFound("中心不存在");
        }
        if (req.getStatus() == 0 && id.equals(SecurityUtils.currentSiteId())) {
            throw BusinessException.badRequest("SITE_IN_USE", "不能停用当前账号所属中心");
        }
        Integer oldStatus = site.getStatus();
        site.setStatus(req.getStatus());
        siteMapper.updateById(site);
        auditService.recordAccount("site", site.getId(), "UPDATE",
                Map.of("siteCode", site.getSiteCode(), "status", oldStatus == null ? -1 : oldStatus),
                Map.of("siteCode", site.getSiteCode(), "status", site.getStatus()));
        return site;
    }
}
