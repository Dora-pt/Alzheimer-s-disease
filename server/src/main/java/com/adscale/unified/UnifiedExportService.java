package com.adscale.unified;

import com.adscale.common.BusinessException;
import com.adscale.entity.Site;
import com.adscale.mapper.SiteMapper;
import com.adscale.security.SecurityUtils;
import com.adscale.service.AuditService;
import lombok.RequiredArgsConstructor;
import org.springframework.core.io.ClassPathResource;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * 统一结果库导出：合并用长表 CSV（UTF-8 BOM）与字段对照表；管理员可跨中心导出，评估者仅本中心。
 */
@Service
@RequiredArgsConstructor
public class UnifiedExportService {

    public static final List<String> MERGE_COLUMNS = List.of(
            "hospital_id", "response_id", "patient_id", "scale_code", "assessment_date", "revision",
            "field_code", "occurrence_key", "purpose", "value_type", "value", "answer_state", "option_code");

    private final JdbcTemplate jdbcTemplate;
    private final AuditService auditService;
    private final SiteMapper siteMapper;

    public byte[] exportCsv(String scaleCode, String hospital, LocalDate dateFrom, LocalDate dateTo) {
        validateRange(dateFrom, dateTo);
        String scope = resolveHospital(siteMapper, hospital);
        StringBuilder sql = new StringBuilder(
                "SELECT r.hospital_id, r.response_id, r.patient_id, r.scale_code, "
                        + "r.assessment_date::text AS assessment_date, r.revision::text AS revision, "
                        + "s.field_code, s.occurrence_key, s.purpose, s.value_type, s.value::text AS value, "
                        + "s.answer_state, s.option_code "
                        + "FROM scale_response r JOIN scale_result s "
                        + "ON s.hospital_id = r.hospital_id AND s.response_id = r.response_id WHERE 1 = 1");
        List<Object> args = new ArrayList<>();
        if (StringUtils.hasText(scaleCode)) {
            sql.append(" AND r.scale_code = ?");
            args.add(scaleCode.trim());
        }
        if (scope != null) {
            sql.append(" AND r.hospital_id = ?");
            args.add(scope);
        }
        if (dateFrom != null) {
            sql.append(" AND r.assessment_date >= ?");
            args.add(dateFrom);
        }
        if (dateTo != null) {
            sql.append(" AND r.assessment_date <= ?");
            args.add(dateTo);
        }
        sql.append(" ORDER BY r.hospital_id, r.response_id, s.field_code, s.occurrence_key");
        List<Map<String, Object>> rows = jdbcTemplate.queryForList(sql.toString(), args.toArray());
        StringBuilder csv = new StringBuilder("﻿");
        csv.append(String.join(",", MERGE_COLUMNS)).append("\r\n");
        for (Map<String, Object> row : rows) {
            for (int i = 0; i < MERGE_COLUMNS.size(); i++) {
                if (i > 0) {
                    csv.append(',');
                }
                Object value = row.get(MERGE_COLUMNS.get(i));
                csv.append(csvCell(value == null ? null : String.valueOf(value)));
            }
            csv.append("\r\n");
        }
        auditService.recordAccount("scale_response", UUID.randomUUID().toString(), "EXPORT_CSV", null,
                Map.of("scaleCode", textOr(scaleCode, "ALL"),
                        "hospital", scope == null ? "ALL" : scope,
                        "dateFrom", dateFrom == null ? "" : dateFrom.toString(),
                        "dateTo", dateTo == null ? "" : dateTo.toString(),
                        "rowCount", rows.size()));
        return csv.toString().getBytes(StandardCharsets.UTF_8);
    }

    public byte[] exportFieldsCsv(String scaleCode) {
        String raw = readResource();
        List<List<String>> rows = UnifiedDictionary.parseCsv(raw);
        String filter = StringUtils.hasText(scaleCode) ? scaleCode.trim() : null;
        StringBuilder csv = new StringBuilder("﻿");
        int written = 0;
        for (int r = 0; r < rows.size(); r++) {
            List<String> row = rows.get(r);
            if (r > 0 && filter != null && (row.isEmpty() || !row.get(0).trim().equalsIgnoreCase(filter))) {
                continue;
            }
            for (int i = 0; i < row.size(); i++) {
                if (i > 0) {
                    csv.append(',');
                }
                csv.append(csvCell(row.get(i)));
            }
            csv.append("\r\n");
            if (r > 0) {
                written++;
            }
        }
        auditService.recordAccount("unified_result_dictionary", UUID.randomUUID().toString(),
                "EXPORT_FIELDS", null,
                Map.of("scaleCode", filter == null ? "ALL" : filter, "rowCount", written));
        return csv.toString().getBytes(StandardCharsets.UTF_8);
    }

    /**
     * 解析导出/统计的医院范围：管理员可按参数指定中心（空=全部），非管理员强制本中心。
     */
    public static String resolveHospital(SiteMapper siteMapper, String requested) {
        String trimmed = StringUtils.hasText(requested) ? requested.trim() : null;
        if (SecurityUtils.hasRole("ADMIN")) {
            return trimmed;
        }
        String siteCode = currentSiteCode(siteMapper);
        if (trimmed != null && !trimmed.equalsIgnoreCase(siteCode)) {
            throw BusinessException.accessDenied();
        }
        return siteCode;
    }

    public static String currentSiteCode(SiteMapper siteMapper) {
        Site site = siteMapper.selectById(SecurityUtils.currentSiteId());
        if (site == null) {
            throw BusinessException.accessDenied();
        }
        return site.getSiteCode();
    }

    public static void validateRange(LocalDate dateFrom, LocalDate dateTo) {
        if (dateFrom != null && dateTo != null && dateFrom.isAfter(dateTo)) {
            throw BusinessException.badRequest("DATE_RANGE_INVALID", "开始日期不能晚于结束日期");
        }
    }

    public static String csvCell(String value) {
        if (value == null) {
            return "";
        }
        boolean quote = value.indexOf(',') >= 0 || value.indexOf('"') >= 0
                || value.indexOf('\n') >= 0 || value.indexOf('\r') >= 0 || !value.equals(value.trim());
        if (!quote) {
            return value;
        }
        return "\"" + value.replace("\"", "\"\"") + "\"";
    }

    private static String textOr(String value, String fallback) {
        return StringUtils.hasText(value) ? value.trim() : fallback;
    }

    private static String readResource() {
        try (InputStream in = new ClassPathResource(UnifiedDictionary.RESOURCE).getInputStream()) {
            return new String(in.readAllBytes(), StandardCharsets.UTF_8);
        } catch (IOException e) {
            throw new IllegalStateException("无法读取统一结果字段字典：" + UnifiedDictionary.RESOURCE, e);
        }
    }
}
