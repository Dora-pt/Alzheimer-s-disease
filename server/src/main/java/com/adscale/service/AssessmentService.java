package com.adscale.service;

import com.adscale.common.BusinessException;
import com.adscale.dto.AssessmentCreateRequest;
import com.adscale.dto.OperationEventRequest;
import com.adscale.dto.ResponseItem;
import com.adscale.dto.ResponseSaveRequest;
import com.adscale.entity.Assessment;
import com.adscale.entity.InviteCode;
import com.adscale.entity.ItemResponse;
import com.adscale.entity.OperationEvent;
import com.adscale.entity.Scale;
import com.adscale.entity.Visit;
import com.adscale.mapper.AssessmentMapper;
import com.adscale.mapper.InviteCodeMapper;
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
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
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
    private final InviteCodeMapper inviteCodeMapper;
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
    private final JdbcTemplate jdbcTemplate;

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
            throw BusinessException.badRequest("BAD_REQUEST", "该访视已存在此量表（每次访视同一量表只需填写一份，如需修改请打回）");
        }

        int role = resolveFilledByRole(scale, req.filledByRole());
        Assessment a = new Assessment();
        a.setSubjectId(visit.getSubjectId());
        a.setVisitId(visitId);
        a.setScaleId(scale.getId());
        a.setScaleVersion(scale.getScaleVersion());
        a.setInformantId(req.informantId());
        a.setRaterId(currentUserId());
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
        ensureFillerEditable(a);
        Integer expected = req.assessmentVersion();
        if (expected == null || !a.getVersion().equals(expected)) {
            throw BusinessException.versionConflict(a.getVersion());
        }
        String raterId = currentUserId();
        // 条件更新抢占版本号，保证并发同版本请求只有一个成功
        int updated = assessmentMapper.update(null, new LambdaUpdateWrapper<Assessment>()
                .eq(Assessment::getId, id)
                .eq(Assessment::getVersion, expected)
                .set(Assessment::getVersion, expected + 1)
                .set(Assessment::getRaterId, raterId)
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
        if (a.getInviteCodeId() != null
                && ((a.getStatus() == null || a.getStatus() != 1)
                    || Boolean.TRUE.equals(a.getSupplementRequired()))) {
            throw BusinessException.badRequest("ASSESSMENT_NOT_READY",
                    "受邀者尚未提交或已打回补填，评估者暂不能确认评分");
        }
        if (requestVersion == null || !a.getVersion().equals(requestVersion)) {
            throw BusinessException.versionConflict(a.getVersion());
        }
        String raterId = currentUserId();
        LocalDateTime now = LocalDateTime.now();
        int updated = assessmentMapper.update(null, new LambdaUpdateWrapper<Assessment>()
                .eq(Assessment::getId, id)
                .eq(Assessment::getVersion, requestVersion)
                .set(Assessment::getVersion, requestVersion + 1)
                .set(Assessment::getStatus, 2)
                .set(Assessment::getSupplementRequired, false)
                .set(Assessment::getRaterId, raterId)
                .set(Assessment::getEndedAt, now)
                .set(Assessment::getUpdatedAt, now));
        if (updated == 0) {
            throw BusinessException.versionConflict(latestVersion(id));
        }
        a.setStatus(2);
        a.setSupplementRequired(false);
        a.setRaterId(raterId);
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

    /**
     * 打回补填：仅受邀已提交（待评）量表；保留全部已有作答，邀请码恢复可用并续期，
     * 受邀者用原码进入同一 assessment 继续补填后重新提交，再由评估者确认评分。
     */
    @Transactional
    public Map<String, Object> returnForSupplement(String id, Integer requestVersion) {
        Assessment a = requireOwned(id);
        Visit visit = visitService.requireOwned(a.getVisitId());
        if (visit.getStatus() != null && visit.getStatus() == 3) {
            throw BusinessException.visitLocked();
        }
        if (a.getInviteCodeId() == null) {
            throw BusinessException.badRequest("BAD_REQUEST", "仅受邀提交的量表可打回补填");
        }
        if (a.getStatus() == null || a.getStatus() != 1) {
            throw BusinessException.badRequest("ASSESSMENT_NOT_READY", "仅待评估的已提交量表可打回补填");
        }
        if (Boolean.TRUE.equals(a.getSupplementRequired())) {
            throw BusinessException.badRequest("ASSESSMENT_NOT_READY", "该量表已打回，等待受邀者补填后重新提交");
        }
        if (requestVersion == null || !a.getVersion().equals(requestVersion)) {
            throw BusinessException.versionConflict(a.getVersion());
        }
        InviteCode ic = inviteCodeMapper.selectById(a.getInviteCodeId());
        if (ic == null || (ic.getStatus() != null && ic.getStatus() == 4)) {
            throw BusinessException.inviteCodeInvalid();
        }
        LocalDateTime now = LocalDateTime.now();
        int updated = assessmentMapper.update(null, new LambdaUpdateWrapper<Assessment>()
                .eq(Assessment::getId, id)
                .eq(Assessment::getVersion, requestVersion)
                .set(Assessment::getVersion, requestVersion + 1)
                .set(Assessment::getSupplementRequired, true)
                .set(Assessment::getUpdatedAt, now));
        if (updated == 0) {
            throw BusinessException.versionConflict(latestVersion(id));
        }
        if (ic.getExpiresAt() == null || !ic.getExpiresAt().isAfter(now.plusHours(24))) {
            ic.setExpiresAt(now.plusHours(24));
        }
        ic.setStatus(1);
        ic.setUpdatedAt(now);
        inviteCodeMapper.updateById(ic);
        a.setSupplementRequired(true);
        a.setVersion(requestVersion + 1);
        auditService.recordAccount("assessment", a.getId(), "RETURN", null, a);
        Map<String, Object> result = new HashMap<>();
        result.put("assessmentVersion", requestVersion + 1);
        result.put("status", 1);
        result.put("expiresAt", ic.getExpiresAt());
        return result;
    }

    /**
     * 打回修改：仅已完成计分（status=2）的量表；保留全部作答仍为同一份记录，
     * 撤回计分结果与统一结果库记录。评估者施测量表回到草稿由评估者修改后重新提交；
     * 受邀填写量表恢复原邀请码并续期，由原受邀者用原码修改重新提交后再确认评分。
     */
    @Transactional
    public Map<String, Object> reopen(String id, Integer requestVersion) {
        Assessment a = requireOwned(id);
        Visit visit = visitService.requireOwned(a.getVisitId());
        if (visit.getStatus() != null && visit.getStatus() == 3) {
            throw BusinessException.visitLocked();
        }
        if (a.getStatus() == null || a.getStatus() != 2) {
            throw BusinessException.badRequest("ASSESSMENT_NOT_READY", "仅已完成计分的量表可打回修改");
        }
        if (requestVersion == null || !a.getVersion().equals(requestVersion)) {
            throw BusinessException.versionConflict(a.getVersion());
        }
        boolean inviteBased = a.getInviteCodeId() != null;
        if (inviteBased) {
            throw BusinessException.badRequest("ASSESSMENT_LOCKED", "受邀填写的量表完成后不可再修改");
        }
        InviteCode ic = null;
        LocalDateTime now = LocalDateTime.now();
        int updated = assessmentMapper.update(null, new LambdaUpdateWrapper<Assessment>()
                .eq(Assessment::getId, id)
                .eq(Assessment::getVersion, requestVersion)
                .set(Assessment::getVersion, requestVersion + 1)
                .set(Assessment::getStatus, 0)
                .set(Assessment::getSupplementRequired, inviteBased)
                .set(Assessment::getTotalScore, null)
                .set(Assessment::getCalcDetail, null)
                .set(Assessment::getCalcStatus, null)
                .set(Assessment::getEndedAt, null)
                .set(Assessment::getUpdatedAt, now));
        if (updated == 0) {
            throw BusinessException.versionConflict(latestVersion(id));
        }
        unifiedResultService.removeOnReopen(a);
        Map<String, Object> result = new HashMap<>();
        if (ic != null) {
            if (ic.getExpiresAt() == null || !ic.getExpiresAt().isAfter(now.plusHours(24))) {
                ic.setExpiresAt(now.plusHours(24));
            }
            ic.setStatus(1);
            ic.setUpdatedAt(now);
            inviteCodeMapper.updateById(ic);
            result.put("expiresAt", ic.getExpiresAt());
        }
        a.setStatus(0);
        a.setSupplementRequired(inviteBased);
        a.setTotalScore(null);
        a.setCalcDetail(null);
        a.setCalcStatus(null);
        a.setEndedAt(null);
        a.setVersion(requestVersion + 1);
        auditService.recordAccount("assessment", a.getId(), "REOPEN", null, a);
        result.put("assessmentVersion", requestVersion + 1);
        result.put("status", 0);
        return result;
    }

    /**
     * 删除评估者施测量表：连同作答、操作事件、附件与统一结果库记录一并删除，
     * 删除后该量表在本访视恢复可重新创建。
     */
    @Transactional
    public void delete(String id) {
        Assessment a = requireOwned(id);
        Visit visit = visitService.requireOwned(a.getVisitId());
        if (visit.getStatus() != null && visit.getStatus() == 3) {
            throw BusinessException.visitLocked();
        }
        if (a.getInviteCodeId() != null) {
            throw BusinessException.badRequest("BAD_REQUEST", "受邀填写的量表不能单独删除，请删除对应邀请码一并作废其量表");
        }
        purge(a);
        auditService.recordAccount("assessment", id, "DELETE", a, null);
    }

    @Transactional(propagation = Propagation.MANDATORY)
    public void purge(Assessment a) {
        String id = a.getId();
        unifiedResultService.removeOnReopen(a);
        jdbcTemplate.update("DELETE FROM attachment WHERE assessment_id = CAST(? AS uuid)", id);
        itemResponseMapper.delete(new LambdaQueryWrapper<ItemResponse>()
                .eq(ItemResponse::getAssessmentId, id));
        operationEventMapper.delete(new LambdaQueryWrapper<OperationEvent>()
                .eq(OperationEvent::getAssessmentId, id));
        assessmentMapper.deleteById(id);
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
        a.setRaterName(userDetailsService.nameOfUserId(a.getRaterId()));
        return a;
    }

    private void enrichAll(List<Assessment> list) {
        Set<String> scaleIds = list.stream()
                .map(Assessment::getScaleId)
                .filter(Objects::nonNull)
                .collect(Collectors.toSet());
        Map<String, Scale> byId = scaleIds.isEmpty() ? Map.of()
                : scaleMapper.selectBatchIds(scaleIds).stream()
                        .collect(Collectors.toMap(Scale::getId, Function.identity()));
        for (Assessment a : list) {
            Scale scale = byId.get(a.getScaleId());
            if (scale != null) {
                a.setScaleCode(scale.getScaleCode());
                a.setScaleName(scale.getScaleName());
            }
            a.setRaterName(userDetailsService.nameOfUserId(a.getRaterId()));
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

    /**
     * 受邀量表按填写者类型区分评估者权限：
     * 受试者自评（filler=1）/知情者填写（filler=2）量表作答归填写者，评估者不能增删改条目；
     * 评估者施测（filler=3）/混合多人（filler=4）量表评估者可录入与修改自己的评定条目。
     * H5-BNT 由受试者填写作答与提示记录，评估者仍需逐卡判定 NAM/CUE，
     * 受邀者条目由 upsertItem 按 entered_by 为空逐项锁定。
     */
    private void ensureFillerEditable(Assessment a) {
        if (a.getInviteCodeId() == null) {
            return;
        }
        Scale scale = scaleMapper.selectById(a.getScaleId());
        if (scale == null) {
            return;
        }
        int filler = scaleService.fillerOf(scale);
        if ((filler == 1 || filler == 2) && !"H5-BNT".equals(scale.getScaleCode())) {
            throw BusinessException.badRequest("ASSESSMENT_READONLY",
                    "受试者/知情者填写的量表由填写者本人作答，评估者不能修改条目");
        }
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
        if (a.getInviteCodeId() != null && Boolean.TRUE.equals(a.getSupplementRequired())) {
            throw BusinessException.badRequest("ASSESSMENT_LOCKED", "已打回补填，等待受邀者补填后重新提交");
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
