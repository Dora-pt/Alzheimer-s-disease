package com.adscale.unified;

import com.adscale.common.BusinessException;
import com.adscale.entity.Assessment;
import com.adscale.entity.ItemResponse;
import com.adscale.entity.Scale;
import com.adscale.entity.Subject;
import com.adscale.entity.Visit;
import com.adscale.mapper.ItemResponseMapper;
import com.adscale.mapper.ScaleMapper;
import com.adscale.mapper.SubjectMapper;
import com.adscale.mapper.VisitMapper;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/**
 * 提交时按统一结果数据库 v1.0.0 写入 scale_response / scale_result；与提交处于同一事务。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class UnifiedResultService {

    private static final String INSERT_RESULT_SQL = "INSERT INTO scale_result ("
            + "hospital_id, response_id, field_code, occurrence_key, purpose, value_type, value, answer_state, option_code"
            + ") VALUES (?, ?, ?, ?, ?, ?, CAST(? AS jsonb), ?, ?)";

    private final UnifiedDictionary dictionary;
    private final ScaleMapper scaleMapper;
    private final VisitMapper visitMapper;
    private final SubjectMapper subjectMapper;
    private final ItemResponseMapper itemResponseMapper;
    private final JdbcTemplate jdbcTemplate;
    private final ObjectMapper objectMapper;

    @Transactional(propagation = Propagation.MANDATORY)
    public void writeOnSubmit(Assessment assessment) {
        Scale scale = scaleMapper.selectById(assessment.getScaleId());
        if (scale == null) {
            throw new IllegalStateException("量表实例关联的量表不存在：" + assessment.getScaleId());
        }
        List<ItemResponse> responses = itemResponseMapper.selectList(new LambdaQueryWrapper<ItemResponse>()
                .eq(ItemResponse::getAssessmentId, assessment.getId()));
        List<LocalAnswer> answers = new ArrayList<>(responses.size());
        for (ItemResponse response : responses) {
            answers.add(toLocalAnswer(response));
        }
        Optional<UnifiedResultPayload> built = UnifiedResultBuilder.build(scale.getScaleCode(), answers, dictionary);
        if (built.isEmpty()) {
            log.warn("量表 {} 无统一结果映射，跳过写入统一结果库（assessmentId={}）",
                    scale.getScaleCode(), assessment.getId());
            return;
        }
        Visit visit = visitMapper.selectById(assessment.getVisitId());
        if (visit == null || visit.getVisitDate() == null) {
            throw invalid("访视缺少评估日期，无法写入统一结果库");
        }
        Subject subject = subjectMapper.selectById(assessment.getSubjectId());
        if (subject == null || subject.getSiteId() == null) {
            throw invalid("受试者缺少机构信息，无法写入统一结果库");
        }
        List<String> siteCodes = jdbcTemplate.queryForList(
                "SELECT site_code FROM site WHERE id = CAST(? AS uuid)", String.class, subject.getSiteId());
        String hospitalId = siteCodes.isEmpty() ? null : siteCodes.get(0);
        String responseId = assessment.getId();
        String patientId = subject.getSubjectNo();
        requireKey("hospital_id", hospitalId, 96);
        requireKey("response_id", responseId, 128);
        requireKey("patient_id", patientId, 128);
        writeSheet(hospitalId, responseId, patientId, built.get().scaleCode(),
                visit.getVisitDate(), built.get().rows());
    }

    private void writeSheet(String hospitalId, String responseId, String patientId, String scaleCode,
                            LocalDate assessmentDate, List<UnifiedResultRow> rows) {
        List<Long> existing = jdbcTemplate.queryForList(
                "SELECT revision FROM scale_response WHERE hospital_id = ? AND response_id = ?",
                Long.class, hospitalId, responseId);
        if (existing.isEmpty()) {
            jdbcTemplate.update(
                    "INSERT INTO scale_response "
                            + "(hospital_id, response_id, patient_id, scale_code, assessment_date, revision) "
                            + "VALUES (?, ?, ?, ?, ?, ?)",
                    hospitalId, responseId, patientId, scaleCode, assessmentDate, 1L);
        } else {
            long oldRevision = existing.get(0);
            int updated = jdbcTemplate.update(
                    "UPDATE scale_response SET patient_id = ?, scale_code = ?, assessment_date = ?, revision = ? "
                            + "WHERE hospital_id = ? AND response_id = ? AND revision = ?",
                    patientId, scaleCode, assessmentDate, oldRevision + 1, hospitalId, responseId, oldRevision);
            if (updated != 1) {
                throw new IllegalStateException("统一结果答卷版本更新冲突：" + responseId);
            }
            jdbcTemplate.update("DELETE FROM scale_result WHERE hospital_id = ? AND response_id = ?",
                    hospitalId, responseId);
        }
        List<Object[]> batch = new ArrayList<>(rows.size());
        for (UnifiedResultRow row : rows) {
            batch.add(new Object[]{
                    hospitalId, responseId, row.fieldCode(), row.occurrenceKey(),
                    row.purpose(), row.valueType(), row.valueJson(), row.answerState(), row.optionCode()
            });
        }
        if (!batch.isEmpty()) {
            jdbcTemplate.batchUpdate(INSERT_RESULT_SQL, batch);
        }
    }

    /** 打回修改时撤回该量表已写入的统一结果库记录，重新提交后再按最新作答写入。 */
    @Transactional(propagation = Propagation.MANDATORY)
    public void removeOnReopen(Assessment assessment) {
        Subject subject = subjectMapper.selectById(assessment.getSubjectId());
        if (subject == null || subject.getSiteId() == null) {
            return;
        }
        List<String> siteCodes = jdbcTemplate.queryForList(
                "SELECT site_code FROM site WHERE id = CAST(? AS uuid)", String.class, subject.getSiteId());
        String hospitalId = siteCodes.isEmpty() ? null : siteCodes.get(0);
        if (hospitalId == null) {
            return;
        }
        String responseId = assessment.getId();
        jdbcTemplate.update("DELETE FROM scale_result WHERE hospital_id = ? AND response_id = ?",
                hospitalId, responseId);
        jdbcTemplate.update("DELETE FROM scale_response WHERE hospital_id = ? AND response_id = ?",
                hospitalId, responseId);
    }

    private LocalAnswer toLocalAnswer(ItemResponse response) {
        boolean isNa = Boolean.TRUE.equals(response.getIsNa());
        JsonNode value = null;
        if (!isNa && response.getValue() != null) {
            try {
                value = objectMapper.readTree(response.getValue());
            } catch (JsonProcessingException e) {
                throw invalid(response.getItemCode() + " 作答值不是合法 JSON");
            }
        }
        String optionCode = response.getOptionCode();
        if (optionCode == null && value != null && value.isTextual()) {
            optionCode = value.asText();
        }
        return new LocalAnswer(response.getItemCode(), value, optionCode, isNa);
    }

    private static void requireKey(String column, String value, int maxLength) {
        if (value == null || value.isEmpty()) {
            throw invalid(column + " 为空，无法写入统一结果库");
        }
        if (value.length() > maxLength) {
            throw invalid(column + " 超过最大长度 " + maxLength);
        }
        if (!value.equals(value.trim())) {
            throw invalid(column + " 不能包含首尾空格");
        }
        for (int i = 0; i < value.length(); i++) {
            if (Character.isISOControl(value.charAt(i))) {
                throw invalid(column + " 不能包含控制字符");
            }
        }
    }

    private static BusinessException invalid(String message) {
        return BusinessException.badRequest(UnifiedResultBuilder.INVALID_CODE, message);
    }
}
