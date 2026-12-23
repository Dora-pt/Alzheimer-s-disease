package com.adscale.service;

import com.adscale.common.BusinessException;
import com.adscale.dto.InviteCodeCreateRequest;
import com.adscale.dto.OperationEventRequest;
import com.adscale.dto.ResponseItem;
import com.adscale.dto.ResponseSaveRequest;
import com.adscale.entity.Assessment;
import com.adscale.entity.AuditLog;
import com.adscale.entity.InviteCode;
import com.adscale.entity.ItemResponse;
import com.adscale.entity.OperationEvent;
import com.adscale.entity.Scale;
import com.adscale.entity.Subject;
import com.adscale.entity.Visit;
import com.adscale.mapper.AssessmentMapper;
import com.adscale.mapper.AuditLogMapper;
import com.adscale.mapper.InviteCodeMapper;
import com.adscale.mapper.ItemResponseMapper;
import com.adscale.mapper.OperationEventMapper;
import com.adscale.security.SecurityUtils;
import com.adscale.security.UserDetailsServiceImpl;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import lombok.SneakyThrows;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.security.SecureRandom;
import java.time.LocalDateTime;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * 邀请码 + 填写模式（无账号）：生成/校验/进入/保存/提交；机构隔离经 subject/visit 归属。
 */
@Service
@RequiredArgsConstructor
public class InviteCodeService {

    private static final char[] CODE_CHARS = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789".toCharArray();

    private final InviteCodeMapper inviteCodeMapper;
    private final AssessmentMapper assessmentMapper;
    private final AuditLogMapper auditLogMapper;
    private final ItemResponseMapper itemResponseMapper;
    private final OperationEventMapper operationEventMapper;
    private final SubjectService subjectService;
    private final VisitService visitService;
    private final ScaleService scaleService;
    private final UserDetailsServiceImpl userDetailsService;
    private final AuditService auditService;
    private final ObjectMapper objectMapper;
    private final SecureRandom random = new SecureRandom();

    @Transactional
    public Map<String, Object> generate(InviteCodeCreateRequest req) {
        Subject subject = subjectService.requireOwned(req.subjectId());
        Visit visit = visitService.requireOwned(req.visitId());
        if (!subject.getId().equals(visit.getSubjectId())) {
            throw BusinessException.badRequest("BAD_REQUEST", "访视不属于该受试者");
        }
        if (req.fillerType() == null || (req.fillerType() != 1 && req.fillerType() != 2)) {
            throw BusinessException.badRequest("VALIDATION_FAILED",
                    "邀请码只用于受试者本人（1）或知情者（2）填写；评估者施测/评定量表请在「新增量表」中直接录入");
        }
        if (req.allowedSections() == null || req.allowedSections().isEmpty()) {
            throw BusinessException.badRequest("VALIDATION_FAILED", "allowedSections 不能为空");
        }
        List<String> occupied = new java.util.ArrayList<>();
        for (String section : req.allowedSections()) {
            if (section == null || section.isBlank()) {
                throw BusinessException.badRequest("VALIDATION_FAILED", "allowedSections 不能包含空值");
            }
            Scale scale;
            try {
                scale = scaleService.resolve(section, null);
            } catch (BusinessException e) {
                throw BusinessException.badRequest("VALIDATION_FAILED", "量表不存在：" + section);
            }
            int filler = scaleService.fillerOf(scale);
            if (filler != 1 && filler != 2) {
                throw BusinessException.badRequest("VALIDATION_FAILED",
                        "量表「" + scale.getScaleName() + "」为评估者施测/混合填写量表，应由评估者在「新增量表」中直接录入，不能通过邀请码授权");
            }
            Assessment existing = assessmentMapper.selectOne(new LambdaQueryWrapper<Assessment>()
                    .eq(Assessment::getVisitId, req.visitId())
                    .eq(Assessment::getScaleId, scale.getId()));
            if (existing != null) {
                occupied.add(scale.getScaleName());
            }
        }
        if (!occupied.isEmpty()) {
            throw BusinessException.badRequest("VALIDATION_FAILED",
                    "本访视已存在量表「" + String.join("」「", occupied)
                            + "」的记录（已填写或填写中），每种量表每次访视只需一份，不能重复通过邀请码授权");
        }
        InviteCode ic = new InviteCode();
        ic.setCode(generateCode());
        ic.setSiteId(SecurityUtils.currentSiteId());
        ic.setSubjectId(req.subjectId());
        ic.setVisitId(req.visitId());
        ic.setInformantId(req.informantId());
        ic.setAllowedSections(toJson(req.allowedSections()));
        ic.setFillerType(req.fillerType());
        ic.setStatus(0);
        ic.setExpiresAt(req.expiresAt() == null ? LocalDateTime.now().plusHours(24) : req.expiresAt());
        ic.setCreatedBy(currentUserId());
        ic.setCreatedAt(LocalDateTime.now());
        ic.setUpdatedAt(LocalDateTime.now());
        inviteCodeMapper.insert(ic);
        auditService.recordAccount("invite_code", ic.getId(), "INSERT", null, ic);
        return Map.of("id", ic.getId(), "code", ic.getCode(), "expiresAt", ic.getExpiresAt());
    }

    public List<InviteCode> list(String subjectId) {
        LambdaQueryWrapper<InviteCode> qw = new LambdaQueryWrapper<>();
        qw.eq(InviteCode::getSiteId, SecurityUtils.currentSiteId());
        qw.ne(InviteCode::getStatus, 4);
        if (subjectId != null && !subjectId.isBlank()) {
            qw.eq(InviteCode::getSubjectId, subjectId);
        }
        qw.orderByDesc(InviteCode::getCreatedAt);
        List<InviteCode> list = inviteCodeMapper.selectList(qw);
        for (InviteCode ic : list) {
            ic.setCreatedByName(userDetailsService.nameOfUserId(ic.getCreatedBy()));
        }
        return list;
    }

    /**
     * 删除邀请码：未提交量表（草稿）一并删除后物理删除；
     * 若已有已提交量表或审计外键引用该码，则置为已作废归档并从列表隐藏，保证历史数据完整。
     */
    @Transactional
    public void delete(String id) {
        InviteCode ic = inviteCodeMapper.selectById(id);
        if (ic == null || !SecurityUtils.currentSiteId().equals(ic.getSiteId())
                || (ic.getStatus() != null && ic.getStatus() == 4)) {
            throw BusinessException.notFound("邀请码不存在");
        }
        List<Assessment> bound = assessmentMapper.selectList(new LambdaQueryWrapper<Assessment>()
                .eq(Assessment::getInviteCodeId, id));
        boolean hasSubmitted = bound.stream()
                .anyMatch(a -> a.getStatus() != null && a.getStatus() >= 1);
        Long auditRefs = auditLogMapper.selectCount(new LambdaQueryWrapper<AuditLog>()
                .eq(AuditLog::getActorRef, id));
        if (hasSubmitted || (auditRefs != null && auditRefs > 0)) {
            ic.setStatus(4);
            ic.setUpdatedAt(LocalDateTime.now());
            inviteCodeMapper.updateById(ic);
            auditService.recordAccount("invite_code", ic.getId(), "ARCHIVE", null, ic);
            return;
        }
        for (Assessment a : bound) {
            itemResponseMapper.delete(new LambdaQueryWrapper<ItemResponse>()
                    .eq(ItemResponse::getAssessmentId, a.getId()));
            operationEventMapper.delete(new LambdaQueryWrapper<OperationEvent>()
                    .eq(OperationEvent::getAssessmentId, a.getId()));
            assessmentMapper.deleteById(a.getId());
        }
        auditService.recordAccount("invite_code", ic.getId(), "DELETE", null, null);
        inviteCodeMapper.deleteById(ic.getId());
    }

    public Map<String, Object> validate(String code) {
        InviteCode ic = requireValid(code);
        Subject s = subjectService.requireExists(ic.getSubjectId());
        if (!ic.getSiteId().equals(s.getSiteId())) {
            throw BusinessException.inviteCodeInvalid();
        }
        List<Map<String, Object>> allowedScales = new java.util.ArrayList<>();
        for (String section : parseJsonList(ic.getAllowedSections())) {
            Scale scale;
            try {
                scale = scaleService.resolve(section, null);
            } catch (BusinessException e) {
                continue;
            }
            allowedScales.add(Map.of(
                    "scaleCode", scale.getScaleCode(),
                    "scaleName", scale.getScaleName(),
                    "filler", scaleService.fillerOf(scale)));
        }
        Map<String, Object> result = new HashMap<>();
        result.put("subjectName", s.getName());
        result.put("subjectNoMasked", SubjectService.mask(s.getSubjectNo()));
        result.put("allowedSections", parseJson(ic.getAllowedSections()));
        result.put("allowedScales", allowedScales);
        result.put("submittedSections", submittedSections(ic));
        result.put("supplementSections", supplementSections(ic));
        result.put("unavailableSections", unavailableSections(ic));
        result.put("fillerType", ic.getFillerType());
        result.put("expiresAt", ic.getExpiresAt());
        result.put("valid", true);
        return result;
    }

    /** 已被评估者打回、等待原受邀者补填的量表编码。 */
    private List<String> supplementSections(InviteCode ic) {
        List<String> result = new java.util.ArrayList<>();
        for (String section : parseJsonList(ic.getAllowedSections())) {
            Scale scale;
            try {
                scale = scaleService.resolve(section, null);
            } catch (BusinessException e) {
                continue;
            }
            Assessment existing = assessmentMapper.selectOne(new LambdaQueryWrapper<Assessment>()
                    .eq(Assessment::getVisitId, ic.getVisitId())
                    .eq(Assessment::getScaleId, scale.getId()));
            if (existing != null && ic.getId().equals(existing.getInviteCodeId())
                    && existing.getStatus() != null && existing.getStatus() == 1
                    && Boolean.TRUE.equals(existing.getSupplementRequired())) {
                result.add(section);
            }
        }
        return result;
    }

    /** 已提交（待评估者确认或已完成）的量表编码，用于填写端区分剩余量表。 */
    private List<String> submittedSections(InviteCode ic) {
        List<String> submitted = new java.util.ArrayList<>();
        for (String section : parseJsonList(ic.getAllowedSections())) {
            Scale scale;
            try {
                scale = scaleService.resolve(section, null);
            } catch (BusinessException e) {
                continue;
            }
            Assessment existing = assessmentMapper.selectOne(new LambdaQueryWrapper<Assessment>()
                    .eq(Assessment::getVisitId, ic.getVisitId())
                    .eq(Assessment::getScaleId, scale.getId()));
            if (existing != null && existing.getStatus() != null && existing.getStatus() >= 1
                    && !(existing.getStatus() == 1 && Boolean.TRUE.equals(existing.getSupplementRequired()))) {
                submitted.add(section);
            }
        }
        return submitted;
    }

    /** 已由其他邀请码填写中（草稿绑定在其他码上）的量表编码，本码不能再进入填写。 */
    private List<String> unavailableSections(InviteCode ic) {
        List<String> result = new java.util.ArrayList<>();
        for (String section : parseJsonList(ic.getAllowedSections())) {
            Scale scale;
            try {
                scale = scaleService.resolve(section, null);
            } catch (BusinessException e) {
                continue;
            }
            Assessment existing = assessmentMapper.selectOne(new LambdaQueryWrapper<Assessment>()
                    .eq(Assessment::getVisitId, ic.getVisitId())
                    .eq(Assessment::getScaleId, scale.getId()));
            if (existing != null && existing.getStatus() != null && existing.getStatus() == 0
                    && existing.getInviteCodeId() != null
                    && !existing.getInviteCodeId().equals(ic.getId())) {
                result.add(section);
            }
        }
        return result;
    }

    @Transactional
    public Map<String, Object> fillEnter(String code, String scaleCode) {
        InviteCode ic = requireValid(code);
        if (!allowed(ic, scaleCode)) {
            throw BusinessException.inviteCodeInvalid();
        }
        Subject subject = subjectService.requireExists(ic.getSubjectId());
        if (!ic.getSiteId().equals(subject.getSiteId())) {
            throw BusinessException.inviteCodeInvalid();
        }
        Scale scale = scaleService.resolve(scaleCode, null);
        int filler = scaleService.fillerOf(scale);
        if (filler != 1 && filler != 2) {
            throw BusinessException.badRequest("VALIDATION_FAILED",
                    "量表「" + scale.getScaleName() + "」为评估者施测/混合填写量表，不能通过邀请码填写");
        }
        Assessment a = locateOrCreate(ic, scale);
        if (ic.getStatus() == 0) {
            ic.setStatus(1); // 使用中
            ic.setUsedAt(LocalDateTime.now());
            ic.setUpdatedAt(LocalDateTime.now());
            inviteCodeMapper.updateById(ic);
        }
        return Map.of(
                "subjectName", subject.getName(),
                "scaleDefinition", scaleService.internalDefinitionJson(scale),
                "assessmentId", a.getId(),
                "assessmentVersion", a.getVersion(),
                "responses", draftResponses(a.getId()),
                "fillerType", ic.getFillerType(),
                "supplementRequired", Boolean.TRUE.equals(a.getSupplementRequired()));
    }

    @Transactional
    public Map<String, Object> fillSave(String code, String assessmentId, ResponseSaveRequest req) {
        InviteCode ic = requireValid(code);
        Assessment a = requireFillAssessment(ic, assessmentId);
        ensureFillWritable(ic, a);
        Integer expected = req.assessmentVersion();
        if (expected == null || !a.getVersion().equals(expected)) {
            throw BusinessException.versionConflict(a.getVersion());
        }
        // 条件更新抢占版本号，保证并发同版本请求只有一个成功
        int updated = assessmentMapper.update(null, new LambdaUpdateWrapper<Assessment>()
                .eq(Assessment::getId, assessmentId)
                .eq(Assessment::getVersion, expected)
                .set(Assessment::getVersion, expected + 1)
                .set(Assessment::getUpdatedAt, LocalDateTime.now()));
        if (updated == 0) {
            throw BusinessException.versionConflict(latestVersion(assessmentId));
        }
        for (ResponseItem item : req.responses()) {
            upsertFillItem(assessmentId, item);
        }
        assessmentMapper.update(null, new LambdaUpdateWrapper<Assessment>()
                .eq(Assessment::getId, assessmentId)
                .set(Assessment::getItemDoneCount, (int) countFillDone(assessmentId)));
        return Map.of("assessmentVersion", expected + 1);
    }

    @Transactional
    public Map<String, Object> fillSubmit(String code, String assessmentId, Integer requestVersion) {
        InviteCode ic = requireValid(code);
        Assessment a = requireFillAssessment(ic, assessmentId);
        ensureFillWritable(ic, a);
        if (requestVersion == null || !a.getVersion().equals(requestVersion)) {
            throw BusinessException.versionConflict(a.getVersion());
        }
        LocalDateTime now = LocalDateTime.now();
        // 受邀者提交只表示「已填完、待评估者确认」：状态置 1 待评，不锁定、不写统一结果、不计分；
        // 评估者确认时经 AssessmentService.submit 统一锁定并计分。
        int updated = assessmentMapper.update(null, new LambdaUpdateWrapper<Assessment>()
                .eq(Assessment::getId, assessmentId)
                .eq(Assessment::getVersion, requestVersion)
                .set(Assessment::getVersion, requestVersion + 1)
                .set(Assessment::getStatus, 1)
                .set(Assessment::getSupplementRequired, false)
                .set(Assessment::getItemDoneCount, (int) countFillDone(assessmentId))
                .set(Assessment::getUpdatedAt, now));
        if (updated == 0) {
            throw BusinessException.versionConflict(latestVersion(assessmentId));
        }
        // 一个邀请码可授权多张量表：仍有未提交量表时保持「使用中」，
        // 全部提交后再置「已提交」使码失效。
        List<String> remaining = new java.util.ArrayList<>();
        for (String section : parseJsonList(ic.getAllowedSections())) {
            Scale scale;
            try {
                scale = scaleService.resolve(section, null);
            } catch (BusinessException e) {
                continue;
            }
            Assessment existing = assessmentMapper.selectOne(new LambdaQueryWrapper<Assessment>()
                    .eq(Assessment::getVisitId, ic.getVisitId())
                    .eq(Assessment::getScaleId, scale.getId()));
            boolean stillOpen = existing == null
                    || (existing.getStatus() != null && existing.getStatus() < 1
                        && (existing.getInviteCodeId() == null
                            || existing.getInviteCodeId().equals(ic.getId())))
                    || (existing.getStatus() != null && existing.getStatus() == 1
                        && Boolean.TRUE.equals(existing.getSupplementRequired())
                        && ic.getId().equals(existing.getInviteCodeId()));
            if (stillOpen) {
                remaining.add(section);
            }
        }
        ic.setStatus(remaining.isEmpty() ? 2 : 1);
        ic.setUpdatedAt(now);
        inviteCodeMapper.updateById(ic);
        a.setStatus(1);
        a.setVersion(requestVersion + 1);
        auditService.recordInvite("assessment", a.getId(), "SUBMIT", ic.getId(), a);
        Map<String, Object> result = new HashMap<>();
        result.put("assessmentVersion", requestVersion + 1);
        result.put("status", 1);
        result.put("remainingSections", remaining);
        return result;
    }

    @Transactional
    public void fillEvents(String code, String assessmentId, List<OperationEventRequest> events) {
        InviteCode ic = requireValid(code);
        requireFillAssessment(ic, assessmentId);
        for (OperationEventRequest e : events) {
            Long exists = operationEventMapper.selectCount(new LambdaQueryWrapper<OperationEvent>()
                    .eq(OperationEvent::getAssessmentId, assessmentId)
                    .eq(OperationEvent::getClientEventId, e.clientEventId()));
            if (exists != null && exists > 0) {
                continue; // 幂等
            }
            OperationEvent ev = new OperationEvent();
            ev.setAssessmentId(assessmentId);
            ev.setClientEventId(e.clientEventId());
            ev.setEventType(e.eventType());
            ev.setItemCode(e.itemCode());
            ev.setPayload(toJson(e.payload()));
            ev.setOccurredAt(e.occurredAt());
            ev.setReceivedAt(LocalDateTime.now());
            operationEventMapper.insert(ev);
        }
    }

    public InviteCode requireValid(String code) {
        InviteCode ic = inviteCodeMapper.selectOne(new LambdaQueryWrapper<InviteCode>()
                .eq(InviteCode::getCode, code));
        if (ic == null) {
            throw BusinessException.inviteCodeInvalid();
        }
        boolean usable = (ic.getStatus() == 0 || ic.getStatus() == 1)
                && ic.getExpiresAt() != null && ic.getExpiresAt().isAfter(LocalDateTime.now());
        if (!usable) {
            throw BusinessException.inviteCodeInvalid();
        }
        return ic;
    }

    private boolean allowed(InviteCode ic, String scaleCode) {
        List<String> sections = parseJsonList(ic.getAllowedSections());
        return sections != null && sections.contains(scaleCode);
    }

    private Assessment locateOrCreate(InviteCode ic, Scale scale) {
        Assessment existing = assessmentMapper.selectOne(new LambdaQueryWrapper<Assessment>()
                .eq(Assessment::getVisitId, ic.getVisitId())
                .eq(Assessment::getScaleId, scale.getId()));
        if (existing != null) {
            boolean supplementOpen = existing.getStatus() != null && existing.getStatus() == 1
                    && Boolean.TRUE.equals(existing.getSupplementRequired())
                    && ic.getId().equals(existing.getInviteCodeId());
            if (existing.getStatus() != null && existing.getStatus() >= 1 && !supplementOpen) {
                throw BusinessException.badRequest("ASSESSMENT_SUBMITTED", "该量表已提交，无需重复填写");
            }
            if (supplementOpen) {
                return existing;
            }
            if (existing.getInviteCodeId() != null
                    && !existing.getInviteCodeId().equals(ic.getId())) {
                throw BusinessException.badRequest("ASSESSMENT_LOCKED",
                        "该量表已由其他邀请码填写中，不能重复填写");
            }
            if (existing.getInviteCodeId() == null) {
                existing.setInviteCodeId(ic.getId());
                existing.setUpdatedAt(LocalDateTime.now());
                assessmentMapper.updateById(existing);
            }
            return existing;
        }
        Visit visit = visitService.requireExistsForSubject(ic.getVisitId(), ic.getSubjectId());
        Assessment a = new Assessment();
        a.setSubjectId(visit.getSubjectId());
        a.setVisitId(ic.getVisitId());
        a.setScaleId(scale.getId());
        a.setScaleVersion(scale.getScaleVersion());
        a.setRaterId(ic.getCreatedBy());
        a.setFilledByRole(ic.getFillerType());
        a.setInformantId(ic.getInformantId());
        a.setInviteCodeId(ic.getId());
        a.setEnteredBy(null);
        a.setStatus(0);
        a.setItemTotalCount(scale.getItemCount());
        a.setItemDoneCount(0);
        a.setVersion(1);
        a.setCreatedBy(ic.getCreatedBy());
        a.setCreatedAt(LocalDateTime.now());
        a.setUpdatedAt(LocalDateTime.now());
        assessmentMapper.insert(a);
        return a;
    }

    private Assessment requireFillAssessment(InviteCode ic, String assessmentId) {
        Assessment a = assessmentMapper.selectById(assessmentId);
        if (a == null || !ic.getId().equals(a.getInviteCodeId())) {
            throw BusinessException.notFound("量表实例不存在");
        }
        return a;
    }

    private Integer latestVersion(String assessmentId) {
        Assessment latest = assessmentMapper.selectById(assessmentId);
        if (latest == null) {
            throw BusinessException.notFound("量表实例不存在");
        }
        return latest.getVersion();
    }

    private void ensureFillWritable(InviteCode ic, Assessment a) {
        Visit visit = visitService.requireExistsForSubject(ic.getVisitId(), ic.getSubjectId());
        if (visit.getStatus() != null && visit.getStatus() == 3) {
            throw BusinessException.visitLocked();
        }
        boolean supplementOpen = a.getStatus() != null && a.getStatus() == 1
                && Boolean.TRUE.equals(a.getSupplementRequired())
                && ic.getId().equals(a.getInviteCodeId());
        if (a.getStatus() != null && a.getStatus() >= 1 && !supplementOpen) {
            throw BusinessException.badRequest("ASSESSMENT_LOCKED", "量表已提交，等待评估者确认，不能修改");
        }
    }

    private List<ItemResponse> draftResponses(String assessmentId) {
        return itemResponseMapper.selectList(new LambdaQueryWrapper<ItemResponse>()
                .eq(ItemResponse::getAssessmentId, assessmentId));
    }

    private long countFillDone(String assessmentId) {
        Long c = itemResponseMapper.selectCount(new LambdaQueryWrapper<ItemResponse>()
                .eq(ItemResponse::getAssessmentId, assessmentId));
        return c == null ? 0 : c;
    }

    private void upsertFillItem(String assessmentId, ResponseItem item) {
        ItemResponse existing = itemResponseMapper.selectOne(new LambdaQueryWrapper<ItemResponse>()
                .eq(ItemResponse::getAssessmentId, assessmentId)
                .eq(ItemResponse::getItemCode, item.itemCode()));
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
            ir.setEnteredBy(null);
            ir.setRecordedAt(LocalDateTime.now());
            ir.setUpdatedAt(LocalDateTime.now());
            itemResponseMapper.insert(ir);
        } else {
            existing.setValue(valueJson);
            existing.setOptionCode(item.optionCode());
            existing.setIsNa(isNa);
            existing.setNaNote(item.naNote());
            existing.setEnteredBy(null);
            existing.setUpdatedAt(LocalDateTime.now());
            itemResponseMapper.updateById(existing);
        }
    }

    private String generateCode() {
        StringBuilder sb = new StringBuilder(12);
        for (int i = 0; i < 12; i++) {
            sb.append(CODE_CHARS[random.nextInt(CODE_CHARS.length)]);
        }
        return sb.toString();
    }

    private String currentUserId() {
        return userDetailsService.userIdOf(SecurityUtils.currentUsername());
    }

    @SneakyThrows
    private String toJson(Object o) {
        return objectMapper.writeValueAsString(o);
    }

    @SneakyThrows
    private Object parseJson(String json) {
        return json == null ? null : objectMapper.readValue(json, Object.class);
    }

    @SneakyThrows
    private List<String> parseJsonList(String json) {
        if (json == null) {
            return List.of();
        }
        return objectMapper.readValue(json, objectMapper.getTypeFactory()
                .constructCollectionType(List.class, String.class));
    }
}
