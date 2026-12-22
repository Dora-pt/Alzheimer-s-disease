package com.adscale.service;

import com.adscale.common.BusinessException;
import com.adscale.dto.AssessmentCreateRequest;
import com.adscale.dto.OperationEventRequest;
import com.adscale.dto.ResponseItem;
import com.adscale.dto.ResponseSaveRequest;
import com.adscale.entity.Assessment;
import com.adscale.entity.ItemResponse;
import com.adscale.entity.OperationEvent;
import com.adscale.entity.Scale;
import com.adscale.entity.Visit;
import com.adscale.mapper.AssessmentMapper;
import com.adscale.mapper.ItemResponseMapper;
import com.adscale.mapper.OperationEventMapper;
import com.adscale.mapper.ScaleMapper;
import com.adscale.security.SecurityUtils;
import com.adscale.security.UserDetailsServiceImpl;
import com.adscale.unified.UnifiedResultService;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import lombok.SneakyThrows;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * 量表实例 + 条目作答：乐观锁（assessmentVersion → 409）、幂等 upsert、操作事件上报。
 */
@Service
@RequiredArgsConstructor
public class AssessmentService {

    private final AssessmentMapper assessmentMapper;
    private final ItemResponseMapper itemResponseMapper;
    private final OperationEventMapper operationEventMapper;
    private final ScaleMapper scaleMapper;
    private final VisitService visitService;
    private final ScaleService scaleService;
    private final UserDetailsServiceImpl userDetailsService;
    private final AuditService auditService;
    private final UnifiedResultService unifiedResultService;
    private final ObjectMapper objectMapper;
    private final ScoringService scoringService;

    @Transactional
    public Assessment create(String visitId, AssessmentCreateRequest req) {
        Visit visit = visitService.requireOwned(visitId);
        if (visit.getStatus() != null && visit.getStatus() == 3) {
            throw BusinessException.visitLocked();
        }
        Scale scale = scaleService.resolve(req.scaleCode(), req.scaleVersion());

        Long dup = assessmentMapper.selectCount(new LambdaQueryWrapper<Assessment>()
                .eq(Assessment::getVisitId, visitId).eq(Assessment::getScaleId, scale.getId()));
        if (dup != null && dup > 0) {
            throw BusinessException.badRequest("BAD_REQUEST", "该访视已存在此量表实例");
        }

        int role = resolveFilledByRole(scale, req.filledByRole());
        Assessment a = new Assessment();
        a.setSubjectId(visit.getSubjectId());
        a.setVisitId(visitId);
        a.setScaleId(scale.getId());
        a.setScaleVersion(scale.getScaleVersion());
        a.setInformantId(req.informantId());
        a.setFilledByRole(role);
        if (role != 3) {
            // 评估者代录：填写者按量表归属（受试者/知情者），录入账号记为评估者
            a.setEnteredBy(currentUserId());
        }
        a.setStatus(0);
        a.setItemTotalCount(scale.getItemCount());
        a.setItemDoneCount(0);
        a.setVersion(1);
        a.setCreatedBy(currentUserId());
        a.setCreatedAt(LocalDateTime.now());
        a.setUpdatedAt(LocalDateTime.now());
        assessmentMapper.insert(a);
        auditService.recordAccount("assessment", a.getId(), "INSERT", null, a);
        enrich(a);
        return a;
    }

    /**
     * 填写者按分类确定：未指定时取量表 filler（4混合由评估者统一提交，记3）；
     * 评估者施测量表（filler=3）只能由评估者录入。
     */
    private int resolveFilledByRole(Scale scale, Integer requested) {
        int scaleFiller = scaleService.fillerOf(scale);
        if (requested == null) {
            return scaleFiller >= 1 && scaleFiller <= 3 ? scaleFiller : 3;
        }
        if (requested < 1 || requested > 4) {
            throw BusinessException.badRequest("VALIDATION_FAILED", "filledByRole 只能为 1–4");
        }
        if (scaleFiller == 3 && requested != 3) {
            throw BusinessException.badRequest("VALIDATION_FAILED", "评估者施测量表只能由评估者录入");
        }
        return requested;
    }

    public Assessment get(String id) {
        return enrich(requireOwned(id));
    }

    public List<Assessment> list(String visitId) {
        visitService.requireOwned(visitId);
        LambdaQueryWrapper<Assessment> qw = new LambdaQueryWrapper<>();
        qw.eq(Assessment::getVisitId, visitId).orderByAsc(Assessment::getCreatedAt);
        List<Assessment> list = assessmentMapper.selectList(qw);
        enrichAll(list);
        return list;
    }

    public List<ItemResponse> responses(String id) {
        requireOwned(id);
        LambdaQueryWrapper<ItemResponse> qw = new LambdaQueryWrapper<>();
        qw.eq(ItemResponse::getAssessmentId, id);
        return itemResponseMapper.selectList(qw);
    }

    @Transactional
    public Map<String, Object> saveResponses(String id, ResponseSaveRequest req) {
        Assessment a = requireOwned(id);
        ensureWritable(a);
        Integer expected = req.assessmentVersion();
        if (expected == null || !a.getVersion().equals(expected)) {
            throw BusinessException.versionConflict(a.getVersion());
        }
        // 条件更新抢占版本号，保证并发同版本请求只有一个成功
        int updated = assessmentMapper.update(null, new LambdaUpdateWrapper<Assessment>()
                .eq(Assessment::getId, id)
                .eq(Assessment::getVersion, expected)
                .set(Assessment::getVersion, expected + 1)
                .set(Assessment::getUpdatedAt, LocalDateTime.now()));
        if (updated == 0) {
            throw BusinessException.versionConflict(latestVersion(id));
        }
        for (ResponseItem item : req.responses()) {
            upsertItem(a, item);
        }
        assessmentMapper.update(null, new LambdaUpdateWrapper<Assessment>()
                .eq(Assessment::getId, id)
                .set(Assessment::getItemDoneCount, (int) countDone(id)));
        return Map.of("assessmentVersion", expected + 1);
    }

    @Transactional
    public Map<String, Object> submit(String id, Integer requestVersion) {
        Assessment a = requireOwned(id);
        ensureWritable(a);
        if (requestVersion == null || !a.getVersion().equals(requestVersion)) {
            throw BusinessException.versionConflict(a.getVersion());
        }
        LocalDateTime now = LocalDateTime.now();
        int updated = assessmentMapper.update(null, new LambdaUpdateWrapper<Assessment>()
                .eq(Assessment::getId, id)
                .eq(Assessment::getVersion, requestVersion)
                .set(Assessment::getVersion, requestVersion + 1)
                .set(Assessment::getStatus, 2)
                .set(Assessment::getEndedAt, now)
                .set(Assessment::getUpdatedAt, now));
        if (updated == 0) {
            throw BusinessException.versionConflict(latestVersion(id));
        }
        a.setStatus(2);
        a.setEndedAt(now);
        a.setVersion(requestVersion + 1);
        auditService.recordAccount("assessment", a.getId(), "SUBMIT", null, a);
        unifiedResultService.writeOnSubmit(a);
        ScoringService.Outcome score = scoringService.scoreOnSubmit(a);
        Map<String, Object> result = new HashMap<>();
        result.put("assessmentVersion", requestVersion + 1);
        result.put("calcStatus", score.calcStatus());
        if (score.totalScore() != null) {
            result.put("totalScore", score.totalScore());
        }
        return result;
    }

    @Transactional
    public Assessment lock(String id) {
        Assessment a = requireOwned(id);
        a.setStatus(3);
        a.setUpdatedAt(LocalDateTime.now());
        assessmentMapper.updateById(a);
        auditService.recordAccount("assessment", a.getId(), "LOCK", null, a);
        enrich(a);
        return a;
    }

    private Assessment enrich(Assessment a) {
        if (a == null || a.getScaleId() == null) {
            return a;
        }
        Scale scale = scaleMapper.selectById(a.getScaleId());
        if (scale != null) {
            a.setScaleCode(scale.getScaleCode());
            a.setScaleName(scale.getScaleName());
        }
        return a;
    }

    private void enrichAll(List<Assessment> list) {
        Set<String> scaleIds = list.stream()
                .map(Assessment::getScaleId)
                .filter(Objects::nonNull)
                .collect(Collectors.toSet());
        if (scaleIds.isEmpty()) {
            return;
        }
        Map<String, Scale> byId = scaleMapper.selectBatchIds(scaleIds).stream()
                .collect(Collectors.toMap(Scale::getId, Function.identity()));
        for (Assessment a : list) {
            Scale scale = byId.get(a.getScaleId());
            if (scale != null) {
                a.setScaleCode(scale.getScaleCode());
                a.setScaleName(scale.getScaleName());
            }
        }
    }

    @Transactional
    public void reportEvents(String id, List<OperationEventRequest> events) {
        requireOwned(id);
        for (OperationEventRequest e : events) {
            Long exists = operationEventMapper.selectCount(new LambdaQueryWrapper<OperationEvent>()
                    .eq(OperationEvent::getAssessmentId, id)
                    .eq(OperationEvent::getClientEventId, e.clientEventId()));
            if (exists != null && exists > 0) {
                continue; // 幂等：重试不重复入库
            }
            OperationEvent ev = new OperationEvent();
            ev.setAssessmentId(id);
            ev.setClientEventId(e.clientEventId());
            ev.setEventType(e.eventType());
            ev.setItemCode(e.itemCode());
            ev.setPayload(toJson(e.payload()));
            ev.setOccurredAt(e.occurredAt());
            ev.setReceivedAt(LocalDateTime.now());
            operationEventMapper.insert(ev);
        }
    }

    public Assessment requireOwned(String id) {
        Assessment a = assessmentMapper.selectById(id);
        if (a == null) {
            throw BusinessException.notFound("量表实例不存在");
        }
        visitService.requireOwned(a.getVisitId());
        return a;
    }

    private Integer latestVersion(String id) {
        Assessment latest = assessmentMapper.selectById(id);
        if (latest == null) {
            throw BusinessException.notFound("量表实例不存在");
        }
        return latest.getVersion();
    }

    /** 访视锁定或量表已完成/已锁定后禁止再修改。 */
    private void ensureWritable(Assessment a) {
        Visit visit = visitService.requireOwned(a.getVisitId());
        if (visit.getStatus() != null && visit.getStatus() == 3) {
            throw BusinessException.visitLocked();
        }
        if (a.getStatus() != null && a.getStatus() >= 2) {
            throw BusinessException.badRequest("ASSESSMENT_LOCKED", "量表已完成或已锁定，禁止修改");
        }
    }

    private void upsertItem(Assessment a, ResponseItem item) {
        String assessmentId = a.getId();
        ItemResponse existing = itemResponseMapper.selectOne(new LambdaQueryWrapper<ItemResponse>()
                .eq(ItemResponse::getAssessmentId, assessmentId)
                .eq(ItemResponse::getItemCode, item.itemCode()));
        // 受邀者填写的条目 entered_by 为空，归填写者所有：评估者不得改写或删除；
        // 评估者只能新增或修改自己录入的评定/评分条目（entered_by 非空）。
        if (existing != null && a.getInviteCodeId() != null && existing.getEnteredBy() == null) {
            throw BusinessException.badRequest("ASSESSMENT_READONLY",
                    "受邀者已填写的作答不可改写：" + item.itemCode());
        }
        boolean isNa = Boolean.TRUE.equals(item.isNa());
        if (!isNa && item.value() == null) {
            // value=null 表示清空该条目（如 VR-04 条件隐藏），删除旧作答避免残留
            if (existing != null) {
                itemResponseMapper.deleteById(existing.getId());
            }
            return;
        }
        String valueJson = isNa ? null : toJson(item.value());
        if (existing == null) {
            ItemResponse ir = new ItemResponse();
            ir.setAssessmentId(assessmentId);
            ir.setItemCode(item.itemCode());
            ir.setValue(valueJson);
            ir.setOptionCode(item.optionCode());
            ir.setIsNa(isNa);
            ir.setNaNote(item.naNote());
            ir.setEnteredBy(currentUserId());
            ir.setRecordedAt(LocalDateTime.now());
            ir.setUpdatedAt(LocalDateTime.now());
            itemResponseMapper.insert(ir);
        } else {
            existing.setValue(valueJson);
            existing.setOptionCode(item.optionCode());
            existing.setIsNa(isNa);
            existing.setNaNote(item.naNote());
            existing.setEnteredBy(currentUserId());
            existing.setUpdatedAt(LocalDateTime.now());
            itemResponseMapper.updateById(existing);
        }
    }

    private long countDone(String assessmentId) {
        Long c = itemResponseMapper.selectCount(new LambdaQueryWrapper<ItemResponse>()
                .eq(ItemResponse::getAssessmentId, assessmentId));
        return c == null ? 0 : c;
    }

    private String currentUserId() {
        return userDetailsService.userIdOf(SecurityUtils.currentUsername());
    }

    @SneakyThrows
    private String toJson(Object o) {
        return o == null ? null : objectMapper.writeValueAsString(o);
    }
}
