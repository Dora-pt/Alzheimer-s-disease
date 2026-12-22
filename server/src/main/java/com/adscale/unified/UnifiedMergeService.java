package com.adscale.unified;

import com.adscale.common.BusinessException;
import com.adscale.dto.UnifiedMergeResult;
import com.adscale.service.AuditService;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.format.DateTimeFormatter;
import java.time.format.ResolverStyle;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.regex.Pattern;

/**
 * 统一结果库导入合并：按 (hospital_id, response_id, revision) 幂等 upsert，冲突与过期版本进入报告，全程审计。
 * 结构/字典校验不通过时整份文件硬失败，不做降级。
 */
@Service
@RequiredArgsConstructor
public class UnifiedMergeService {

    public static final String INVALID_CODE = "UNIFIED_IMPORT_INVALID";

    private static final Set<String> PURPOSES =
            Set.of("response", "rating", "derived", "clinical", "diagnosis", "follow_up");
    private static final Set<String> VALUE_TYPES =
            Set.of("number", "choice", "choices", "text", "texts", "date", "time", "duration");
    private static final Set<String> ANSWER_STATES = Set.of(
            "answered", "blank", "unknown", "not_tested", "not_checked", "not_obtained",
            "not_applicable", "na", "skipped", "refused", "unable", "no_informant", "informant_refused");
    private static final Pattern OCCURRENCE = Pattern.compile("^[1-9][0-9]{0,8}$");
    private static final BigDecimal MAX_DURATION = BigDecimal.valueOf(4294967295L);
    private static final DateTimeFormatter TIME_FORMAT =
            DateTimeFormatter.ofPattern("HH:mm").withResolverStyle(ResolverStyle.STRICT);

    private static final String INSERT_RESULT_SQL = "INSERT INTO scale_result ("
            + "hospital_id, response_id, field_code, occurrence_key, purpose, value_type, value, answer_state, option_code"
            + ") VALUES (?, ?, ?, ?, ?, ?, CAST(? AS jsonb), ?, ?)";

    private final JdbcTemplate jdbcTemplate;
    private final AuditService auditService;
    private final UnifiedDictionary dictionary;
    private final ObjectMapper objectMapper;

    @Transactional
    public UnifiedMergeResult importCsv(MultipartFile file) {
        if (file == null || file.isEmpty()) {
            throw invalid("上传文件为空");
        }
        String content;
        try {
            content = new String(file.getBytes(), StandardCharsets.UTF_8);
        } catch (IOException e) {
            throw invalid("无法读取上传文件");
        }
        List<ResponseGroup> groups = parseGroups(content);
        int inserted = 0;
        int updated = 0;
        int unchanged = 0;
        List<UnifiedMergeResult.Conflict> conflicts = new ArrayList<>();
        List<UnifiedMergeResult.Conflict> stale = new ArrayList<>();
        for (ResponseGroup g : groups) {
            List<Map<String, Object>> head = jdbcTemplate.queryForList(
                    "SELECT patient_id, scale_code, assessment_date::text AS assessment_date, revision "
                            + "FROM scale_response WHERE hospital_id = ? AND response_id = ?",
                    g.hospitalId, g.responseId);
            if (head.isEmpty()) {
                insertHeader(g);
                insertRows(g);
                inserted++;
                continue;
            }
            Map<String, Object> local = head.get(0);
            long localRevision = ((Number) local.get("revision")).longValue();
            if (g.revision < localRevision) {
                stale.add(new UnifiedMergeResult.Conflict(g.hospitalId, g.responseId,
                        localRevision, g.revision, "本地版本较新，跳过"));
                continue;
            }
            boolean metadataSame = g.patientId.equals(local.get("patient_id"))
                    && g.scaleCode.equals(local.get("scale_code"))
                    && g.assessmentDate.toString().equals(local.get("assessment_date"));
            if (g.revision == localRevision) {
                if (metadataSame && resultsEqual(g)) {
                    unchanged++;
                } else {
                    conflicts.add(new UnifiedMergeResult.Conflict(g.hospitalId, g.responseId,
                            localRevision, g.revision, "同一版本内容不一致"));
                }
                continue;
            }
            int changed = jdbcTemplate.update(
                    "UPDATE scale_response SET patient_id = ?, scale_code = ?, assessment_date = ?, revision = ? "
                            + "WHERE hospital_id = ? AND response_id = ? AND revision = ?",
                    g.patientId, g.scaleCode, g.assessmentDate, g.revision,
                    g.hospitalId, g.responseId, localRevision);
            if (changed != 1) {
                throw new IllegalStateException("统一结果答卷版本更新冲突：" + g.responseId);
            }
            jdbcTemplate.update("DELETE FROM scale_result WHERE hospital_id = ? AND response_id = ?",
                    g.hospitalId, g.responseId);
            insertRows(g);
            updated++;
        }
        Map<String, Object> audit = new LinkedHashMap<>();
        audit.put("fileName", file.getOriginalFilename());
        audit.put("totalResponses", groups.size());
        audit.put("inserted", inserted);
        audit.put("updated", updated);
        audit.put("unchanged", unchanged);
        audit.put("conflicts", conflicts.size());
        audit.put("stale", stale.size());
        auditService.recordAccount("scale_response", UUID.randomUUID().toString(), "IMPORT_MERGE", null, audit);
        return new UnifiedMergeResult(groups.size(), inserted, updated, unchanged, conflicts, stale);
    }

    List<ResponseGroup> parseGroups(String content) {
        String text = content;
        if (!text.isEmpty() && text.charAt(0) == '﻿') {
            text = text.substring(1);
        }
        List<CsvLine> lines = parseCsv(text);
        if (lines.isEmpty()) {
            throw invalid("CSV 文件为空");
        }
        List<String> header = lines.get(0).cells;
        Map<String, Integer> col = new HashMap<>();
        for (int i = 0; i < header.size(); i++) {
            String name = header.get(i).trim();
            if (col.put(name, i) != null) {
                throw invalid("CSV 表头重复列：" + name);
            }
        }
        Set<String> required = Set.copyOf(UnifiedExportService.MERGE_COLUMNS);
        for (String name : required) {
            if (!col.containsKey(name)) {
                throw invalid("CSV 缺少列：" + name);
            }
        }
        for (String name : col.keySet()) {
            if (!required.contains(name)) {
                throw invalid("CSV 含未知列：" + name);
            }
        }
        if (lines.size() < 2) {
            throw invalid("CSV 没有数据行");
        }
        Map<String, ResponseGroup> groups = new LinkedHashMap<>();
        for (int li = 1; li < lines.size(); li++) {
            CsvLine line = lines.get(li);
            int lineNo = line.line;
            if (line.cells.size() > header.size()) {
                for (int k = header.size(); k < line.cells.size(); k++) {
                    if (!line.cells.get(k).trim().isEmpty()) {
                        throw invalid("第 " + lineNo + " 行列数超出表头");
                    }
                }
            }
            String[] v = new String[header.size()];
            for (int i = 0; i < header.size(); i++) {
                v[i] = i < line.cells.size() ? line.cells.get(i) : "";
            }
            String hospitalId = key(lineNo, "hospital_id", v[col.get("hospital_id")], 96);
            String responseId = key(lineNo, "response_id", v[col.get("response_id")], 128);
            String patientId = key(lineNo, "patient_id", v[col.get("patient_id")], 128);
            String scaleCode = key(lineNo, "scale_code", v[col.get("scale_code")], 64);
            String dateText = v[col.get("assessment_date")].trim();
            LocalDate assessmentDate = parseDate(lineNo, dateText);
            long revision = parseRevision(lineNo, v[col.get("revision")].trim());

            Map<String, UnifiedField> fields = dictionary.fieldsOf(scaleCode);
            if (fields == null) {
                throw invalid("第 " + lineNo + " 行未知量表编码：" + scaleCode);
            }
            String fieldCode = v[col.get("field_code")].trim();
            UnifiedField field = fieldCode.isEmpty() ? null : fields.get(fieldCode);
            if (field == null) {
                throw invalid("第 " + lineNo + " 行未知字段编码：" + fieldCode);
            }
            String occurrenceKey = v[col.get("occurrence_key")].trim();
            if (!"default".equals(occurrenceKey) && !OCCURRENCE.matcher(occurrenceKey).matches()) {
                throw invalid("第 " + lineNo + " 行 occurrence_key 非法：" + occurrenceKey);
            }
            String purpose = v[col.get("purpose")].trim();
            if (!PURPOSES.contains(purpose) || !purpose.equals(field.purpose())) {
                throw invalid("第 " + lineNo + " 行 purpose 与字典不符：" + purpose);
            }
            String valueType = v[col.get("value_type")].trim();
            if (!VALUE_TYPES.contains(valueType) || !valueType.equals(field.valueType())) {
                throw invalid("第 " + lineNo + " 行 value_type 与字典不符：" + valueType);
            }
            if ("texts".equals(valueType) && !"default".equals(occurrenceKey)) {
                throw invalid("第 " + lineNo + " 行 texts 类型只允许 occurrence_key=default");
            }
            String answerState = v[col.get("answer_state")].trim();
            if (!ANSWER_STATES.contains(answerState)) {
                throw invalid("第 " + lineNo + " 行 answer_state 非法：" + answerState);
            }
            String optionCode = v[col.get("option_code")].trim();
            if (optionCode.isEmpty()) {
                optionCode = null;
            }
            if (optionCode != null) {
                if ("answered".equals(answerState) || !("choice".equals(valueType) || "choices".equals(valueType))) {
                    throw invalid("第 " + lineNo + " 行 option_code 不能出现在已作答或非选择题行");
                }
                if (optionCode.length() > 128) {
                    throw invalid("第 " + lineNo + " 行 option_code 超长");
                }
                UnifiedOption option = field.option(optionCode);
                if (option == null || option.missingState() == null || !option.missingState().equals(answerState)) {
                    throw invalid("第 " + lineNo + " 行 option_code 与字典/缺失态不符：" + optionCode);
                }
            }
            String rawValue = v[col.get("value")].trim();
            String valueJson = rawValue.isEmpty() ? null : rawValue;
            validateValue(lineNo, field, valueType, answerState, valueJson);

            ResponseGroup group = groups.computeIfAbsent(hospitalId + "	" + responseId,
                    k -> new ResponseGroup(hospitalId, responseId, patientId, scaleCode, assessmentDate, revision));
            if (!group.patientId.equals(patientId) || !group.scaleCode.equals(scaleCode)
                    || !group.assessmentDate.equals(assessmentDate) || group.revision != revision) {
                throw invalid("第 " + lineNo + " 行答卷元数据与同文件前序行不一致");
            }
            String rowKey = fieldCode + "	" + occurrenceKey;
            if (group.rows.put(rowKey, new MergedRow(fieldCode, occurrenceKey, purpose, valueType,
                    valueJson, answerState, optionCode)) != null) {
                throw invalid("第 " + lineNo + " 行同一答卷内字段重复：" + fieldCode);
            }
        }
        return new ArrayList<>(groups.values());
    }

    private void validateValue(int lineNo, UnifiedField field, String valueType,
                               String answerState, String valueJson) {
        if (!"answered".equals(answerState)) {
            if (valueJson != null) {
                throw invalid("第 " + lineNo + " 行缺失态不能携带 value");
            }
            return;
        }
        if (valueJson == null) {
            throw invalid("第 " + lineNo + " 行已作答字段缺少 value");
        }
        JsonNode node;
        try {
            node = objectMapper.readTree(valueJson);
        } catch (JsonProcessingException e) {
            throw invalid("第 " + lineNo + " 行 value 不是合法 JSON");
        }
        switch (valueType) {
            case "number" -> validateNumber(lineNo, field, node);
            case "duration" -> validateDuration(lineNo, node);
            case "choice" -> validateChoice(lineNo, field, node);
            case "text" -> {
                if (node == null || !node.isTextual() || node.asText().trim().isEmpty()) {
                    throw invalid("第 " + lineNo + " 行 text 值必须为非空字符串");
                }
            }
            case "date" -> {
                if (node == null || !node.isTextual()) {
                    throw invalid("第 " + lineNo + " 行 date 值必须为字符串");
                }
                try {
                    LocalDate date = LocalDate.parse(node.asText());
                    if (date.getYear() < 1000 || date.getYear() > 9999) {
                        throw invalid("第 " + lineNo + " 行 date 超出范围");
                    }
                } catch (RuntimeException e) {
                    throw invalid("第 " + lineNo + " 行 date 格式非法");
                }
            }
            case "time" -> {
                if (node == null || !node.isTextual()) {
                    throw invalid("第 " + lineNo + " 行 time 值必须为字符串");
                }
                try {
                    LocalTime.parse(node.asText(), TIME_FORMAT);
                } catch (RuntimeException e) {
                    throw invalid("第 " + lineNo + " 行 time 格式非法");
                }
            }
            case "choices" -> validateChoices(lineNo, field, node);
            case "texts" -> {
                if (node == null || !node.isArray()) {
                    throw invalid("第 " + lineNo + " 行 texts 值必须为字符串数组");
                }
                for (JsonNode element : node) {
                    if (!element.isTextual()) {
                        throw invalid("第 " + lineNo + " 行 texts 元素必须为字符串");
                    }
                }
            }
            default -> throw invalid("第 " + lineNo + " 行 value_type 非法");
        }
    }

    private void validateNumber(int lineNo, UnifiedField field, JsonNode node) {
        if (node == null || !node.isNumber()) {
            throw invalid("第 " + lineNo + " 行 number 值必须为数字");
        }
        BigDecimal value = node.decimalValue().stripTrailingZeros();
        if (value.scale() < 0) {
            value = value.setScale(0);
        }
        if (field.minimum() != null && value.compareTo(field.minimum()) < 0) {
            throw invalid("第 " + lineNo + " 行数值低于字典下限：" + field.fieldCode());
        }
        if (field.maximum() != null && value.compareTo(field.maximum()) > 0) {
            throw invalid("第 " + lineNo + " 行数值高于字典上限：" + field.fieldCode());
        }
        if (field.decimals() != null && value.scale() > field.decimals()) {
            throw invalid("第 " + lineNo + " 行小数位数超出字典上限：" + field.fieldCode());
        }
    }

    private void validateDuration(int lineNo, JsonNode node) {
        if (node == null || !node.isNumber()) {
            throw invalid("第 " + lineNo + " 行 duration 值必须为非负整数秒");
        }
        BigDecimal value = node.decimalValue().stripTrailingZeros();
        if (value.scale() > 0 || value.signum() < 0 || value.compareTo(MAX_DURATION) > 0) {
            throw invalid("第 " + lineNo + " 行 duration 超出范围或非整数");
        }
    }

    private void validateChoice(int lineNo, UnifiedField field, JsonNode node) {
        if (node == null || !node.isTextual()) {
            throw invalid("第 " + lineNo + " 行 choice 值必须为字符串");
        }
        String code = node.asText();
        if (!field.options().isEmpty()) {
            UnifiedOption option = field.option(code);
            if (option == null || option.missingState() != null) {
                throw invalid("第 " + lineNo + " 行 choice 不在字典选项中：" + code);
            }
        }
    }

    private void validateChoices(int lineNo, UnifiedField field, JsonNode node) {
        if (node == null || !node.isArray()) {
            throw invalid("第 " + lineNo + " 行 choices 值必须为字符串数组");
        }
        Set<String> seen = new HashSet<>();
        List<String> codes = new ArrayList<>();
        for (JsonNode element : node) {
            if (!element.isTextual()) {
                throw invalid("第 " + lineNo + " 行 choices 元素必须为字符串");
            }
            String code = element.asText();
            if (!field.options().isEmpty()) {
                UnifiedOption option = field.option(code);
                if (option == null || option.missingState() != null) {
                    throw invalid("第 " + lineNo + " 行 choices 不在字典选项中：" + code);
                }
            }
            if (!seen.add(code)) {
                throw invalid("第 " + lineNo + " 行 choices 选项重复：" + code);
            }
            codes.add(code);
        }
        if (codes.isEmpty() && !field.allowEmpty()) {
            throw invalid("第 " + lineNo + " 行 choices 不允许空数组");
        }
        if (codes.size() > 1 && codes.stream().anyMatch(field::isExclusive)) {
            throw invalid("第 " + lineNo + " 行 choices 含互斥选项");
        }
    }

    private static String key(int lineNo, String column, String raw, int maxLength) {
        String value = raw.trim();
        if (value.isEmpty()) {
            throw invalid("第 " + lineNo + " 行 " + column + " 为空");
        }
        if (value.length() > maxLength) {
            throw invalid("第 " + lineNo + " 行 " + column + " 超过最大长度 " + maxLength);
        }
        for (int i = 0; i < value.length(); i++) {
            if (Character.isISOControl(value.charAt(i))) {
                throw invalid("第 " + lineNo + " 行 " + column + " 含控制字符");
            }
        }
        return value;
    }

    private static LocalDate parseDate(int lineNo, String raw) {
        try {
            LocalDate date = LocalDate.parse(raw);
            if (date.getYear() < 1000 || date.getYear() > 9999) {
                throw invalid("第 " + lineNo + " 行 assessment_date 超出范围");
            }
            return date;
        } catch (BusinessException e) {
            throw e;
        } catch (RuntimeException e) {
            throw invalid("第 " + lineNo + " 行 assessment_date 格式非法：" + raw);
        }
    }

    private static long parseRevision(int lineNo, String raw) {
        try {
            long revision = Long.parseLong(raw);
            if (revision <= 0) {
                throw invalid("第 " + lineNo + " 行 revision 必须为正整数");
            }
            return revision;
        } catch (NumberFormatException e) {
            throw invalid("第 " + lineNo + " 行 revision 非法：" + raw);
        }
    }

    private void insertHeader(ResponseGroup g) {
        jdbcTemplate.update(
                "INSERT INTO scale_response (hospital_id, response_id, patient_id, scale_code, assessment_date, revision) "
                        + "VALUES (?, ?, ?, ?, ?, ?)",
                g.hospitalId, g.responseId, g.patientId, g.scaleCode, g.assessmentDate, g.revision);
    }

    private void insertRows(ResponseGroup g) {
        List<Object[]> batch = new ArrayList<>(g.rows.size());
        for (MergedRow row : g.rows.values()) {
            batch.add(new Object[]{
                    g.hospitalId, g.responseId, row.fieldCode(), row.occurrenceKey(),
                    row.purpose(), row.valueType(), row.valueJson(), row.answerState(), row.optionCode()
            });
        }
        if (!batch.isEmpty()) {
            jdbcTemplate.batchUpdate(INSERT_RESULT_SQL, batch);
        }
    }

    private boolean resultsEqual(ResponseGroup g) {
        List<Map<String, Object>> rows = jdbcTemplate.queryForList(
                "SELECT field_code, occurrence_key, purpose, value_type, value::text AS value, answer_state, option_code "
                        + "FROM scale_result WHERE hospital_id = ? AND response_id = ?",
                g.hospitalId, g.responseId);
        if (rows.size() != g.rows.size()) {
            return false;
        }
        Map<String, Map<String, Object>> byKey = new HashMap<>();
        for (Map<String, Object> row : rows) {
            byKey.put(row.get("field_code") + "	" + row.get("occurrence_key"), row);
        }
        for (Map.Entry<String, MergedRow> entry : g.rows.entrySet()) {
            Map<String, Object> local = byKey.get(entry.getKey());
            if (local == null) {
                return false;
            }
            MergedRow remote = entry.getValue();
            if (!remote.purpose().equals(local.get("purpose"))
                    || !remote.valueType().equals(local.get("value_type"))
                    || !remote.answerState().equals(local.get("answer_state"))
                    || !java.util.Objects.equals(remote.optionCode(), local.get("option_code"))
                    || !jsonEquals(remote.valueJson(), (String) local.get("value"))) {
                return false;
            }
        }
        return true;
    }

    private boolean jsonEquals(String a, String b) {
        if (a == null || b == null) {
            return a == b;
        }
        try {
            JsonNode na = objectMapper.readTree(a);
            JsonNode nb = objectMapper.readTree(b);
            if (na != null && nb != null && na.isNumber() && nb.isNumber()) {
                return na.decimalValue().compareTo(nb.decimalValue()) == 0;
            }
            return na != null && na.equals(nb);
        } catch (JsonProcessingException e) {
            return false;
        }
    }

    private static List<CsvLine> parseCsv(String content) {
        List<CsvLine> out = new ArrayList<>();
        List<String> row = new ArrayList<>();
        StringBuilder cell = new StringBuilder();
        boolean inQuotes = false;
        boolean touched = false;
        int line = 1;
        int rowLine = 1;
        int i = 0;
        int n = content.length();
        while (i < n) {
            char ch = content.charAt(i++);
            if (inQuotes) {
                if (ch == '"') {
                    if (i < n && content.charAt(i) == '"') {
                        cell.append('"');
                        i++;
                    } else {
                        inQuotes = false;
                    }
                } else {
                    if (ch == '\n') {
                        line++;
                    }
                    cell.append(ch);
                }
            } else if (ch == '"') {
                if (!touched) {
                    rowLine = line;
                    touched = true;
                }
                inQuotes = true;
            } else if (ch == ',') {
                if (!touched) {
                    rowLine = line;
                    touched = true;
                }
                row.add(cell.toString());
                cell.setLength(0);
            } else if (ch == '\n') {
                if (touched || cell.length() > 0 || !row.isEmpty()) {
                    row.add(cell.toString());
                    out.add(new CsvLine(rowLine, row));
                    row = new ArrayList<>();
                }
                cell.setLength(0);
                touched = false;
                line++;
            } else if (ch != '\r') {
                if (!touched) {
                    rowLine = line;
                    touched = true;
                }
                cell.append(ch);
            }
        }
        if (inQuotes) {
            throw invalid("CSV 引号未闭合（起始行 " + rowLine + "）");
        }
        if (touched || cell.length() > 0 || !row.isEmpty()) {
            row.add(cell.toString());
            out.add(new CsvLine(rowLine, row));
        }
        out.removeIf(l -> l.cells.size() == 1 && l.cells.get(0).trim().isEmpty());
        return out;
    }

    private static BusinessException invalid(String message) {
        return BusinessException.badRequest(INVALID_CODE, message);
    }

    private record CsvLine(int line, List<String> cells) {
    }

    record MergedRow(String fieldCode, String occurrenceKey, String purpose, String valueType,
                     String valueJson, String answerState, String optionCode) {
    }

    static final class ResponseGroup {
        final String hospitalId;
        final String responseId;
        final String patientId;
        final String scaleCode;
        final LocalDate assessmentDate;
        final long revision;
        final Map<String, MergedRow> rows = new LinkedHashMap<>();

        ResponseGroup(String hospitalId, String responseId, String patientId, String scaleCode,
                      LocalDate assessmentDate, long revision) {
            this.hospitalId = hospitalId;
            this.responseId = responseId;
            this.patientId = patientId;
            this.scaleCode = scaleCode;
            this.assessmentDate = assessmentDate;
            this.revision = revision;
        }
    }
}
