package com.adscale.service;

import com.adscale.common.BusinessException;
import com.adscale.dto.SubjectRequest;
import com.adscale.entity.Subject;
import com.adscale.mapper.SubjectMapper;
import com.adscale.security.SecurityUtils;
import com.adscale.security.UserDetailsServiceImpl;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.time.LocalDateTime;
import java.util.UUID;

/**
 * 受试者主档：机构隔离 + 脱敏 + 软删除 + 审计。
 */
@Service
@RequiredArgsConstructor
public class SubjectService {

    private final SubjectMapper subjectMapper;
    private final UserDetailsServiceImpl userDetailsService;
    private final AuditService auditService;

    @Transactional
    public Subject create(SubjectRequest req) {
        Subject s = new Subject();
        apply(s, req);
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
        auditService.recordAccount("subject", s.getId(), "INSERT", null, s);
        return s;
    }

    public Subject get(String id) {
        Subject s = requireOwned(id);
        mask(s);
        return s;
    }

    public Page<Subject> list(int page, int size, String name, String subjectNo) {
        LambdaQueryWrapper<Subject> qw = new LambdaQueryWrapper<>();
        qw.eq(Subject::getIsDeleted, false)
          .eq(Subject::getSiteId, SecurityUtils.currentSiteId());
        if (StringUtils.hasText(name)) {
            qw.like(Subject::getName, name);
        }
        if (StringUtils.hasText(subjectNo)) {
            qw.eq(Subject::getSubjectNo, subjectNo);
        }
        qw.orderByDesc(Subject::getCreatedAt);
        Page<Subject> result = subjectMapper.selectPage(new Page<>(page, size), qw);
        result.getRecords().forEach(this::mask);
        return result;
    }

    @Transactional
    public Subject update(String id, SubjectRequest req) {
        Subject s = requireOwned(id);
        apply(s, req);
        s.setUpdatedBy(currentUserId());
        s.setUpdatedAt(LocalDateTime.now());
        subjectMapper.updateById(s);
        auditService.recordAccount("subject", s.getId(), "UPDATE", null, s);
        return s;
    }

    @Transactional
    public void delete(String id) {
        Subject s = requireOwned(id);
        s.setIsDeleted(true);
        s.setUpdatedBy(currentUserId());
        s.setUpdatedAt(LocalDateTime.now());
        subjectMapper.updateById(s);
        auditService.recordAccount("subject", s.getId(), "DELETE", null, s);
    }

    /** 校验存在、未删除且属于当前中心。 */
    public Subject requireOwned(String id) {
        Subject s = subjectMapper.selectById(id);
        if (s == null || Boolean.TRUE.equals(s.getIsDeleted())
                || !SecurityUtils.currentSiteId().equals(s.getSiteId())) {
            throw BusinessException.notFound("受试者不存在");
        }
        return s;
    }

    private void apply(Subject s, SubjectRequest req) {
        s.setName(req.name());
        s.setNamePy(req.namePy());
        s.setGender(req.gender());
        s.setBirthDate(req.birthDate());
        s.setIdCardNo(req.idCardNo());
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

    private String currentUserId() {
        return userDetailsService.userIdOf(SecurityUtils.currentUsername());
    }

    private String generateSubjectNo() {
        return "S" + UUID.randomUUID().toString().replace("-", "").substring(0, 12).toUpperCase();
    }

    /** 身份证/手机号脱敏（DB-12）。 */
    private void mask(Subject s) {
        s.setIdCardNo(mask(s.getIdCardNo()));
    }

    static String mask(String v) {
        if (v == null || v.length() <= 7) {
            return v;
        }
        return v.substring(0, 3) + "***" + v.substring(v.length() - 4);
    }
}
