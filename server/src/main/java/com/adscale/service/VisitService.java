package com.adscale.service;

import com.adscale.common.BusinessException;
import com.adscale.dto.VisitRequest;
import com.adscale.entity.Visit;
import com.adscale.mapper.VisitMapper;
import com.adscale.security.SecurityUtils;
import com.adscale.security.UserDetailsServiceImpl;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.List;

/**
 * 访视：基线/随访，机构隔离经 subject 归属校验；锁定后只读（DB-01）。
 */
@Service
@RequiredArgsConstructor
public class VisitService {

    private final VisitMapper visitMapper;
    private final SubjectService subjectService;
    private final UserDetailsServiceImpl userDetailsService;
    private final AuditService auditService;

    @Transactional
    public Visit create(String subjectId, VisitRequest req) {
        subjectService.requireOwned(subjectId);
        Visit v = new Visit();
        v.setSubjectId(subjectId);
        v.setVisitType(req.visitType());
        v.setVisitDate(req.visitDate());
        v.setAgeAtVisit(req.ageAtVisit());
        v.setPlannedFollowupDate(req.plannedFollowupDate());
        v.setVisitNo(nextVisitNo(subjectId));
        v.setStatus(0);
        v.setCreatedBy(currentUserId());
        v.setCreatedAt(LocalDateTime.now());
        v.setUpdatedAt(LocalDateTime.now());
        v.setVersion(1);
        visitMapper.insert(v);
        auditService.recordAccount("visit", v.getId(), "INSERT", null, v);
        return v;
    }

    public List<Visit> list(String subjectId) {
        subjectService.requireOwned(subjectId);
        LambdaQueryWrapper<Visit> qw = new LambdaQueryWrapper<>();
        qw.eq(Visit::getSubjectId, subjectId).orderByAsc(Visit::getVisitNo);
        return visitMapper.selectList(qw);
    }

    public Visit get(String id) {
        return requireOwned(id);
    }

    @Transactional
    public Visit update(String id, VisitRequest req) {
        Visit v = requireOwned(id);
        if (v.getStatus() != null && v.getStatus() == 3) {
            throw BusinessException.visitLocked();
        }
        v.setVisitType(req.visitType());
        v.setVisitDate(req.visitDate());
        v.setAgeAtVisit(req.ageAtVisit());
        v.setPlannedFollowupDate(req.plannedFollowupDate());
        v.setUpdatedBy(currentUserId());
        v.setUpdatedAt(LocalDateTime.now());
        visitMapper.updateById(v);
        auditService.recordAccount("visit", v.getId(), "UPDATE", null, v);
        return v;
    }

    @Transactional
    public Visit lock(String id) {
        Visit v = requireOwned(id);
        v.setStatus(3);
        v.setUpdatedBy(currentUserId());
        v.setUpdatedAt(LocalDateTime.now());
        visitMapper.updateById(v);
        auditService.recordAccount("visit", v.getId(), "LOCK", null, v);
        return v;
    }

    public Visit requireOwned(String id) {
        Visit v = visitMapper.selectById(id);
        if (v == null) {
            throw BusinessException.notFound("访视不存在");
        }
        subjectService.requireOwned(v.getSubjectId());
        return v;
    }

    /** 邀请码填写模式使用：校验访视存在且属于邀请码绑定的受试者。 */
    public Visit requireExistsForSubject(String id, String subjectId) {
        Visit v = visitMapper.selectById(id);
        if (v == null || !v.getSubjectId().equals(subjectId)) {
            throw BusinessException.notFound("访视不存在");
        }
        return v;
    }

    private int nextVisitNo(String subjectId) {
        Long count = visitMapper.selectCount(new LambdaQueryWrapper<Visit>().eq(Visit::getSubjectId, subjectId));
        return count == null ? 0 : count.intValue();
    }

    private String currentUserId() {
        return userDetailsService.userIdOf(SecurityUtils.currentUsername());
    }
}
