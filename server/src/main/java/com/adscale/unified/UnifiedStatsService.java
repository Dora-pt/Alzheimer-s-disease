package com.adscale.unified;

import com.adscale.common.BusinessException;
import com.adscale.dto.UnifiedScaleStats;
import com.adscale.dto.UnifiedStatsOverview;
import com.adscale.entity.Site;
import com.adscale.mapper.SiteMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * 统一结果统计：例数/完成率/均值极值/分段分布；按中心范围与量表筛选。
 */
@Service
@RequiredArgsConstructor
public class UnifiedStatsService {

    private final JdbcTemplate jdbcTemplate;
    private final UnifiedDictionary dictionary;
    private final SiteMapper siteMapper;

    public UnifiedStatsOverview overview(String hospital, LocalDate dateFrom, LocalDate dateTo) {
        UnifiedExportService.validateRange(dateFrom, dateTo);
        String scope = UnifiedExportService.resolveHospital(siteMapper, hospital);
        List<Object> args = new ArrayList<>();
        StringBuilder where = scopeFilter(scope, dateFrom, dateTo, args);
        List<Map<String, Object>> scaleRows = jdbcTemplate.queryForList(
                "SELECT r.scale_code, COUNT(*) AS responses, COUNT(DISTINCT r.patient_id) AS patients "
                        + "FROM scale_response r WHERE 1 = 1" + where
                        + " GROUP BY r.scale_code", args.toArray());
        Map<String, long[]> byScale = new HashMap<>();
        for (Map<String, Object> row : scaleRows) {
            byScale.put((String) row.get("scale_code"), new long[]{
                    ((Number) row.get("responses")).longValue(),
                    ((Number) row.get("patients")).longValue()});
        }
        List<UnifiedStatsOverview.ScaleCount> scales = new ArrayList<>();
        for (String code : dictionary.scaleCodes()) {
            long[] counts = byScale.get(code);
            if (counts == null || counts[0] == 0) {
                continue;
            }
            scales.add(new UnifiedStatsOverview.ScaleCount(
                    code, dictionary.scaleTitle(code), counts[0], counts[1]));
        }
        List<Map<String, Object>> hospitalRows = jdbcTemplate.queryForList(
                "SELECT r.hospital_id, COUNT(*) AS responses, COUNT(DISTINCT r.patient_id) AS patients "
                        + "FROM scale_response r WHERE 1 = 1" + where
                        + " GROUP BY r.hospital_id ORDER BY r.hospital_id", args.toArray());
        Map<String, String> siteNames = new HashMap<>();
        for (Site site : siteMapper.selectList(null)) {
            siteNames.put(site.getSiteCode(), site.getSiteName());
        }
        List<UnifiedStatsOverview.HospitalCount> hospitals = new ArrayList<>();
        for (Map<String, Object> row : hospitalRows) {
            String hospitalId = (String) row.get("hospital_id");
            hospitals.add(new UnifiedStatsOverview.HospitalCount(
                    hospitalId, siteNames.getOrDefault(hospitalId, hospitalId),
                    ((Number) row.get("responses")).longValue(),
                    ((Number) row.get("patients")).longValue()));
        }
        return new UnifiedStatsOverview(scales, hospitals);
    }

    public UnifiedScaleStats scaleStats(String scaleCode, String hospital,
                                        LocalDate dateFrom, LocalDate dateTo) {
        UnifiedExportService.validateRange(dateFrom, dateTo);
        if (!StringUtils.hasText(scaleCode)) {
            throw BusinessException.badRequest("SCALE_REQUIRED", "请选择量表");
        }
        String code = scaleCode.trim();
        Map<String, UnifiedField> fields = dictionary.fieldsOf(code);
        if (fields == null) {
            throw BusinessException.notFound("未知量表编码：" + code);
        }
        String scope = UnifiedExportService.resolveHospital(siteMapper, hospital);
        List<Object> args = new ArrayList<>();
        args.add(code);
        StringBuilder where = new StringBuilder(" AND r.scale_code = ?");
        where.append(scopeFilter(scope, dateFrom, dateTo, args));
        List<Map<String, Object>> totalRows = jdbcTemplate.queryForList(
                "SELECT COUNT(*) AS responses, COUNT(DISTINCT r.patient_id) AS patients "
                        + "FROM scale_response r WHERE 1 = 1" + where, args.toArray());
        Map<String, Object> total = totalRows.get(0);
        long responseCount = ((Number) total.get("responses")).longValue();
        long patientCount = ((Number) total.get("patients")).longValue();

        List<Map<String, Object>> aggRows = jdbcTemplate.queryForList(
                "SELECT s.field_code, "
                        + "COUNT(*) FILTER (WHERE s.answer_state = 'answered') AS answered, "
                        + "AVG(CASE WHEN s.answer_state = 'answered' AND s.value_type IN ('number', 'duration') "
                        + "THEN (s.value #>> '{}')::numeric END) AS mean_val, "
                        + "MIN(CASE WHEN s.answer_state = 'answered' AND s.value_type IN ('number', 'duration') "
                        + "THEN (s.value #>> '{}')::numeric END) AS min_val, "
                        + "MAX(CASE WHEN s.answer_state = 'answered' AND s.value_type IN ('number', 'duration') "
                        + "THEN (s.value #>> '{}')::numeric END) AS max_val "
                        + "FROM scale_result s JOIN scale_response r "
                        + "ON r.hospital_id = s.hospital_id AND r.response_id = s.response_id "
                        + "WHERE 1 = 1" + where + " GROUP BY s.field_code", args.toArray());
        Map<String, Map<String, Object>> aggByField = new HashMap<>();
        for (Map<String, Object> row : aggRows) {
            aggByField.put((String) row.get("field_code"), row);
        }

        List<Map<String, Object>> distRows = jdbcTemplate.queryForList(
                "SELECT s.field_code, s.answer_state, s.option_code, "
                        + "CASE WHEN s.value_type IN ('number', 'duration') THEN (s.value #>> '{}')::numeric::text "
                        + "WHEN s.value_type IN ('choice', 'text', 'date', 'time') THEN s.value #>> '{}' "
                        + "ELSE NULL END AS raw_value, "
                        + "COUNT(*) AS cnt "
                        + "FROM scale_result s JOIN scale_response r "
                        + "ON r.hospital_id = s.hospital_id AND r.response_id = s.response_id "
                        + "WHERE 1 = 1" + where
                        + " GROUP BY s.field_code, s.answer_state, s.option_code, "
                        + "CASE WHEN s.value_type IN ('number', 'duration') THEN (s.value #>> '{}')::numeric::text "
                        + "WHEN s.value_type IN ('choice', 'text', 'date', 'time') THEN s.value #>> '{}' "
                        + "ELSE NULL END", args.toArray());
        Map<String, List<Map<String, Object>>> distByField = new HashMap<>();
        for (Map<String, Object> row : distRows) {
            distByField.computeIfAbsent((String) row.get("field_code"), k -> new ArrayList<>()).add(row);
        }

        List<UnifiedScaleStats.FieldStats> stats = new ArrayList<>();
        for (UnifiedField field : fields.values()) {
            Map<String, Object> agg = aggByField.get(field.fieldCode());
            long answered = agg == null ? 0 : ((Number) agg.get("answered")).longValue();
            BigDecimal completionRate = responseCount == 0
                    ? null
                    : BigDecimal.valueOf(answered)
                            .divide(BigDecimal.valueOf(responseCount), 4, RoundingMode.HALF_UP);
            BigDecimal mean = null;
            BigDecimal min = null;
            BigDecimal max = null;
            if (agg != null) {
                mean = round2(agg.get("mean_val"));
                min = plain(agg.get("min_val"));
                max = plain(agg.get("max_val"));
            }
            long missing = Math.max(0, responseCount - answered);
            List<UnifiedScaleStats.DistributionItem> distribution =
                    distribution(field, distByField.get(field.fieldCode()));
            stats.add(new UnifiedScaleStats.FieldStats(
                    field.fieldCode(), field.label(), field.purpose(), field.valueType(), field.core(),
                    answered, completionRate, mean, min, max, missing, distribution));
        }
        return new UnifiedScaleStats(code, dictionary.scaleTitle(code), responseCount, patientCount, stats);
    }

    private static List<UnifiedScaleStats.DistributionItem> distribution(
            UnifiedField field, List<Map<String, Object>> rows) {
        if (field.levels() != null && !field.levels().isEmpty()) {
            Map<String, Long> counts = new HashMap<>();
            if (rows != null) {
                for (Map<String, Object> row : rows) {
                    if (!"answered".equals(row.get("answer_state"))) {
                        continue;
                    }
                    Object raw = row.get("raw_value");
                    if (raw == null) {
                        continue;
                    }
                    String key = normalizeNumber(String.valueOf(raw));
                    if (key != null) {
                        counts.merge(key, ((Number) row.get("cnt")).longValue(), Long::sum);
                    }
                }
            }
            List<UnifiedScaleStats.DistributionItem> items = new ArrayList<>();
            for (UnifiedLevel level : field.levels()) {
                String key = normalizeNumber(level.code());
                items.add(new UnifiedScaleStats.DistributionItem(
                        level.code(), level.label(), key == null ? 0 : counts.getOrDefault(key, 0L)));
            }
            return items;
        }
        if ("choice".equals(field.valueType()) && field.options() != null && !field.options().isEmpty()) {
            Map<String, Long> answeredCounts = new HashMap<>();
            Map<String, Long> optionMissingCounts = new HashMap<>();
            if (rows != null) {
                for (Map<String, Object> row : rows) {
                    long cnt = ((Number) row.get("cnt")).longValue();
                    String state = (String) row.get("answer_state");
                    String optionCode = (String) row.get("option_code");
                    if ("answered".equals(state)) {
                        Object raw = row.get("raw_value");
                        if (raw != null) {
                            answeredCounts.merge(String.valueOf(raw), cnt, Long::sum);
                        }
                    } else if (optionCode != null) {
                        optionMissingCounts.merge(optionCode + " " + state, cnt, Long::sum);
                    }
                }
            }
            List<UnifiedScaleStats.DistributionItem> items = new ArrayList<>();
            for (UnifiedOption option : field.options()) {
                long cnt = option.missingState() != null
                        ? optionMissingCounts.getOrDefault(option.code() + " " + option.missingState(), 0L)
                        : answeredCounts.getOrDefault(option.code(), 0L);
                items.add(new UnifiedScaleStats.DistributionItem(option.code(), option.label(), cnt));
            }
            return items;
        }
        return null;
    }

    private static String normalizeNumber(String raw) {
        try {
            BigDecimal value = new BigDecimal(raw).stripTrailingZeros();
            if (value.scale() < 0) {
                value = value.setScale(0);
            }
            return value.toPlainString();
        } catch (NumberFormatException e) {
            return null;
        }
    }

    private static BigDecimal round2(Object value) {
        if (value == null) {
            return null;
        }
        return ((BigDecimal) value).setScale(2, RoundingMode.HALF_UP).stripTrailingZeros();
    }

    private static BigDecimal plain(Object value) {
        if (value == null) {
            return null;
        }
        BigDecimal decimal = ((BigDecimal) value).stripTrailingZeros();
        if (decimal.scale() < 0) {
            decimal = decimal.setScale(0);
        }
        return decimal;
    }

    private static StringBuilder scopeFilter(String scope, LocalDate dateFrom, LocalDate dateTo,
                                             List<Object> args) {
        StringBuilder where = new StringBuilder();
        if (scope != null) {
            where.append(" AND r.hospital_id = ?");
            args.add(scope);
        }
        if (dateFrom != null) {
            where.append(" AND r.assessment_date >= ?");
            args.add(dateFrom);
        }
        if (dateTo != null) {
            where.append(" AND r.assessment_date <= ?");
            args.add(dateTo);
        }
        return where;
    }
}
