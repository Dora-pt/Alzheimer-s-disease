package com.adscale.service;

import com.adscale.common.BusinessException;
import com.adscale.common.CryptoService;
import com.adscale.dto.SubjectRequest;
import com.adscale.entity.Subject;
import com.adscale.mapper.SubjectMapper;
import com.adscale.security.SecurityUtils;
import com.adscale.security.UserDetailsServiceImpl;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.BeanUtils;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.time.LocalDateTime;
import java.util.UUID;

/**
 * 受试者主档：机构隔离 + 脱敏 + 软删除 + 审计；证件号 AES-GCM 密文存储（DB-12）。
 */
@Service
@RequiredArgsConstructor
public class SubjectService {

    private final SubjectMapper subjectMapper;
    private final UserDetailsServiceImpl userDetailsService;
    private final AuditService auditService;
    private final CryptoService crypto;

    @Transactional
    public Subject create(SubjectRequest req) {
        Subject s = new Subject();
        apply(s, req, null);
        s.setId(null);
        s.setSiteId(SecurityUtils.currentSiteId());
        s.setSubjectNo(generateSubjectNo());
        s.setSubjectStatus(req.subjectStatus() == null ? 1 : req.subjectStatus());
        s.setCreatedBy(currentUserId());
        s.setCreatedAt(LocalDateTime.now());
        s.setUpdatedAt(LocalDateTime.now());
        s.setVersion(1);
        s.setIsDeleted(false);
        subjectMapper.insert(s);
        auditService.recordAccount("subject", s.getId(), "INSERT", null, redacted(s));
        maskDetail(s);
        return s;
    }

    public Subject get(String id) {
        Subject s = requireOwned(id);
        maskDetail(s);
        return s;
    }

    public Page<Subject> list(int page, int size, String name, String subjectNo) {
        return list(page, size, name, subjectNo, null);
    }

    public Page<Subject> list(int page, int size, String name, String subjectNo, String keyword) {
        LambdaQueryWrapper<Subject> qw = new LambdaQueryWrapper<>();
        qw.eq(Subject::getIsDeleted, false)
          .eq(Subject::getSiteId, SecurityUtils.currentSiteId());
        if (StringUtils.hasText(name)) {
            qw.like(Subject::getName, name);
        }
        if (StringUtils.hasText(subjectNo)) {
            qw.eq(Subject::getSubjectNo, subjectNo);
        }
        if (StringUtils.hasText(keyword)) {
            String kw = keyword.trim();
            String kwUpper = kw.toUpperCase();
            qw.and(w -> w.like(Subject::getName, kw)
                    .or().like(Subject::getNamePy, kw)
                    .or().like(Subject::getSubjectNo, kwUpper));
        }
        qw.orderByDesc(Subject::getCreatedAt);
        Page<Subject> result = subjectMapper.selectPage(new Page<>(page, size), qw);
        result.getRecords().forEach(this::maskList);
        return result;
    }

    @Transactional
    public Subject update(String id, SubjectRequest req) {
        Subject s = requireOwned(id);
        apply(s, req, s.getIdCardNo());
        if (req.subjectStatus() != null) {
            s.setSubjectStatus(req.subjectStatus());
        }
        s.setUpdatedBy(currentUserId());
        s.setUpdatedAt(LocalDateTime.now());
        subjectMapper.updateById(s);
        auditService.recordAccount("subject", s.getId(), "UPDATE", null, redacted(s));
        maskDetail(s);
        return s;
    }

    @Transactional
    public void delete(String id) {
        Subject s = requireOwned(id);
        s.setIsDeleted(true);
        s.setUpdatedBy(currentUserId());
        s.setUpdatedAt(LocalDateTime.now());
        subjectMapper.updateById(s);
        auditService.recordAccount("subject", s.getId(), "DELETE", null, redacted(s));
    }

    /** 校验存在、未删除且属于当前中心（账号接口使用）。 */
    public Subject requireOwned(String id) {
        Subject s = subjectMapper.selectById(id);
        if (s == null || Boolean.TRUE.equals(s.getIsDeleted())
                || !SecurityUtils.currentSiteId().equals(s.getSiteId())) {
            throw BusinessException.notFound("受试者不存在");
        }
        return s;
    }

    /** 校验存在且未删除（邀请码填写模式使用，机构归属由邀请码绑定关系约束）。 */
    public Subject requireExists(String id) {
        Subject s = subjectMapper.selectById(id);
        if (s == null || Boolean.TRUE.equals(s.getIsDeleted())) {
            throw BusinessException.notFound("受试者不存在");
        }
        return s;
    }

    private void apply(Subject s, SubjectRequest req, String existingIdCard) {
        s.setName(req.name());
        s.setNamePy(req.namePy());
        s.setGender(req.gender());
        s.setBirthDate(req.birthDate());
        s.setIdCardNo(protectIdCard(req.idCardNo(), existingIdCard));
        s.setPhone(req.phone());
        s.setPhone2(req.phone2());
        s.setWechat(req.wechat());
        s.setEducationYears(req.educationYears());
        s.setEduLevel(req.eduLevel());
        s.setOccupation(req.occupation());
        s.setWorkType(req.workType());
        s.setMaritalStatus(req.maritalStatus());
        s.setAddress(req.address());
        s.setHeightCm(req.heightCm());
        s.setWeightKg(req.weightKg());
        s.setCaseSource(req.caseSource());
        s.setDiagnosisCode(req.diagnosisCode());
        s.setEnrollDate(req.enrollDate());
        s.setRemark(req.remark());
    }

    private String protectIdCard(String input, String existingCipher) {
        if (input == null) {
            return null;
        }
        String v = input.trim();
        if (v.isEmpty()) {
            return null;
        }
        if (crypto.isEncrypted(v)) {
            return v;
        }
        if (v.contains("*")) {
            // 前端回传脱敏值：更新时保留原密文，新建时视为未填写
            return existingCipher;
        }
        return crypto.encrypt(v);
    }

    private String currentUserId() {
        return userDetailsService.userIdOf(SecurityUtils.currentUsername());
    }

    private String generateSubjectNo() {
        return "S" + UUID.randomUUID().toString().replace("-", "").substring(0, 12).toUpperCase();
    }

    /** 详情/写接口：证件号脱敏，手机号完整（数据字典 §14）。 */
    private void maskDetail(Subject s) {
        s.setIdCardNo(mask(plainIdCard(s.getIdCardNo())));
    }

    /** 列表：证件号脱敏，手机号中间四位掩码。 */
    private void maskList(Subject s) {
        maskDetail(s);
        s.setPhone(maskPhone(s.getPhone()));
        s.setPhone2(maskPhone(s.getPhone2()));
    }

    /** 审计快照：证件号与手机号均脱敏，不落明文。 */
    private Subject redacted(Subject s) {
        Subject c = new Subject();
        BeanUtils.copyProperties(s, c);
        c.setIdCardNo(mask(plainIdCard(s.getIdCardNo())));
        c.setPhone(maskPhone(s.getPhone()));
        c.setPhone2(maskPhone(s.getPhone2()));
        return c;
    }

    private String plainIdCard(String stored) {
        return stored == null ? null : crypto.decryptIfNeeded(stored);
    }

    static String mask(String v) {
        if (v == null || v.length() <= 7) {
            return v;
        }
        return v.substring(0, 3) + "***" + v.substring(v.length() - 4);
    }

    static String maskPhone(String v) {
        if (v == null || v.length() != 11) {
            return v;
        }
        return v.substring(0, 3) + "****" + v.substring(7);
    }
}
