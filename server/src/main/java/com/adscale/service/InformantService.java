package com.adscale.service;

import com.adscale.common.BusinessException;
import com.adscale.dto.InformantRequest;
import com.adscale.entity.Informant;
import com.adscale.mapper.InformantMapper;
import com.adscale.security.SecurityUtils;
import com.adscale.security.UserDetailsServiceImpl;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.List;

/**
 * 知情者：按受试者维护，机构隔离经 subject 归属校验。
 */
@Service
@RequiredArgsConstructor
public class InformantService {

    private final InformantMapper informantMapper;
    private final SubjectService subjectService;
    private final UserDetailsServiceImpl userDetailsService;
    private final AuditService auditService;

    @Transactional
    public Informant create(String subjectId, InformantRequest req) {
        subjectService.requireOwned(subjectId); // 校验受试者归属
        Informant i = new Informant();
        i.setSubjectId(subjectId);
        apply(i, req);
        i.setCreatedBy(currentUserId());
        i.setCreatedAt(LocalDateTime.now());
        i.setUpdatedAt(LocalDateTime.now());
        informantMapper.insert(i);
        auditService.recordAccount("informant", i.getInformantId(), "INSERT", null, i);
        return i;
    }

    public List<Informant> list(String subjectId) {
        subjectService.requireOwned(subjectId);
        LambdaQueryWrapper<Informant> qw = new LambdaQueryWrapper<>();
        qw.eq(Informant::getSubjectId, subjectId).orderByDesc(Informant::getCreatedAt);
        return informantMapper.selectList(qw);
    }

    @Transactional
    public Informant update(String informantId, InformantRequest req) {
        Informant i = requireOwned(informantId);
        apply(i, req);
        i.setUpdatedBy(currentUserId());
        i.setUpdatedAt(LocalDateTime.now());
        informantMapper.updateById(i);
        auditService.recordAccount("informant", i.getInformantId(), "UPDATE", null, i);
        return i;
    }

    private Informant requireOwned(String informantId) {
        Informant i = informantMapper.selectById(informantId);
        if (i == null) {
            throw BusinessException.notFound("知情者不存在");
        }
        subjectService.requireOwned(i.getSubjectId()); // 归属校验
        return i;
    }

    private void apply(Informant i, InformantRequest req) {
        i.setName(req.name());
        i.setRelationCode(req.relationCode());
        i.setPhoneCipher(req.phoneCipher());
        i.setLiveTogether(req.liveTogether());
        i.setIsPrimary(req.isPrimary() == null ? false : req.isPrimary());
    }

    private String currentUserId() {
        return userDetailsService.userIdOf(SecurityUtils.currentUsername());
    }
}
