package com.adscale.unified;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.core.io.ClassPathResource;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.io.InputStream;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

@Component
public class UnifiedDictionary {

    public static final String RESOURCE = "unified-result/fields.csv";

    private final Map<String, Map<String, UnifiedField>> byScale;

    public UnifiedDictionary() {
        this(readResource());
    }

    public UnifiedDictionary(String csvContent) {
        this.byScale = parse(csvContent);
    }

    public Map<String, UnifiedField> fieldsOf(String scaleCode) {
        return byScale.get(scaleCode);
    }

    public UnifiedField field(String scaleCode, String fieldCode) {
        Map<String, UnifiedField> fields = byScale.get(scaleCode);
        return fields == null ? null : fields.get(fieldCode);
    }

    public int scaleCount() {
        return byScale.size();
    }

    public int fieldCount() {
        return byScale.values().stream().mapToInt(Map::size).sum();
    }

    public List<String> scaleCodes() {
        return List.copyOf(byScale.keySet());
    }

    public String scaleTitle(String scaleCode) {
        Map<String, UnifiedField> fields = byScale.get(scaleCode);
        if (fields == null || fields.isEmpty()) {
            return scaleCode;
        }
        return fields.values().iterator().next().title();
    }

    private static String readResource() {
        try (InputStream in = new ClassPathResource(RESOURCE).getInputStream()) {
            return new String(in.readAllBytes(), StandardCharsets.UTF_8);
        } catch (IOException e) {
            throw new IllegalStateException("无法加载统一结果字段字典：" + RESOURCE, e);
        }
    }

    private static Map<String, Map<String, UnifiedField>> parse(String csvContent) {
        List<List<String>> rows = parseCsv(stripBom(csvContent));
        if (rows.isEmpty()) {
            throw new IllegalStateException("统一结果字段字典为空");
        }
        List<String> header = rows.get(0);
        Map<String, Integer> col = new LinkedHashMap<>();
        for (int i = 0; i < header.size(); i++) {
            col.put(header.get(i).trim(), i);
        }
        ObjectMapper mapper = new ObjectMapper();
        Map<String, Map<String, UnifiedField>> result = new LinkedHashMap<>();
        for (int r = 1; r < rows.size(); r++) {
            List<String> row = rows.get(r);
            String scaleCode = cell(row, col, "scale_code");
            String fieldCode = cell(row, col, "field_code");
            UnifiedField field = new UnifiedField(
                    scaleCode,
                    cell(row, col, "title"),
                    fieldCode,
                    cell(row, col, "label"),
                    "1".equals(cell(row, col, "core")),
                    cell(row, col, "purpose"),
                    cell(row, col, "value_type"),
                    decimalOrNull(cell(row, col, "minimum")),
                    decimalOrNull(cell(row, col, "maximum")),
                    intOrNull(cell(row, col, "decimals")),
                    "1".equals(cell(row, col, "allow_empty")),
                    parseExclusive(cell(row, col, "exclusive"), mapper),
                    parseOptions(cell(row, col, "options"), mapper),
                    parseLevels(cell(row, col, "levels"), mapper));
            Map<String, UnifiedField> fields = result.computeIfAbsent(scaleCode, k -> new LinkedHashMap<>());
            if (fields.putIfAbsent(fieldCode, field) != null) {
                throw new IllegalStateException("统一结果字段字典重复定义：" + scaleCode + "." + fieldCode);
            }
        }
        return result;
    }

    private static String stripBom(String s) {
        return !s.isEmpty() && s.charAt(0) == '﻿' ? s.substring(1) : s;
    }

    private static String cell(List<String> row, Map<String, Integer> col, String name) {
        Integer idx = col.get(name);
        if (idx == null) {
            throw new IllegalStateException("统一结果字段字典缺少列：" + name);
        }
        return idx < row.size() ? row.get(idx).trim() : "";
    }

    private static BigDecimal decimalOrNull(String s) {
        return s.isEmpty() ? null : new BigDecimal(s);
    }

    private static Integer intOrNull(String s) {
        return s.isEmpty() ? null : Integer.valueOf(s);
    }

    private static List<String> parseExclusive(String raw, ObjectMapper mapper) {
        if (raw == null || raw.isEmpty()) {
            return List.of();
        }
        try {
            JsonNode node = mapper.readTree(raw);
            List<String> codes = new ArrayList<>();
            for (JsonNode item : node) {
                codes.add(item.asText());
            }
            return Collections.unmodifiableList(codes);
        } catch (IOException e) {
            throw new IllegalStateException("统一结果字段字典 exclusive 非法：" + raw, e);
        }
    }

    private static List<UnifiedOption> parseOptions(String raw, ObjectMapper mapper) {
        if (raw == null || raw.isEmpty()) {
            return List.of();
        }
        try {
            JsonNode node = mapper.readTree(raw);
            List<UnifiedOption> options = new ArrayList<>();
            for (JsonNode item : node) {
                String code = item.get(0).asText();
                String label = item.get(1).asText();
                JsonNode missing = item.get(2);
                String missingState = missing == null || missing.isNull() ? null : missing.asText();
                options.add(new UnifiedOption(code, label, missingState));
            }
            return Collections.unmodifiableList(options);
        } catch (IOException e) {
            throw new IllegalStateException("统一结果字段字典 options 非法：" + raw, e);
        }
    }

    private static List<UnifiedLevel> parseLevels(String raw, ObjectMapper mapper) {
        if (raw == null || raw.isEmpty()) {
            return List.of();
        }
        try {
            JsonNode node = mapper.readTree(raw);
            List<UnifiedLevel> levels = new ArrayList<>();
            for (JsonNode item : node) {
                levels.add(new UnifiedLevel(item.get(0).asText(), item.get(1).asText()));
            }
            return Collections.unmodifiableList(levels);
        } catch (IOException e) {
            throw new IllegalStateException("统一结果字段字典 levels 非法：" + raw, e);
        }
    }

    public static List<List<String>> parseCsv(String content) {

        List<List<String>> rows = new ArrayList<>();
        List<String> row = new ArrayList<>();
        StringBuilder cell = new StringBuilder();
        boolean inQuotes = false;
        boolean any = false;
        int i = 0;
        int n = content.length();
        while (i < n) {
            char c = content.charAt(i++);
            if (inQuotes) {
                if (c == '"') {
                    if (i < n && content.charAt(i) == '"') {
                        cell.append('"');
                        i++;
                    } else {
                        inQuotes = false;
                    }
                } else {
                    cell.append(c);
                }
            } else if (c == '"') {
                inQuotes = true;
            } else if (c == ',') {
                row.add(cell.toString());
                cell.setLength(0);
                any = true;
            } else if (c == '\n') {
                row.add(cell.toString());
                cell.setLength(0);
                if (any || row.size() > 1 || !row.get(0).isEmpty()) {
                    rows.add(row);
                }
                row = new ArrayList<>();
                any = false;
            } else if (c != '\r') {
                cell.append(c);
                any = true;
            }
        }
        if (cell.length() > 0 || any || !row.isEmpty()) {
            row.add(cell.toString());
            rows.add(row);
        }
        return rows;
    }
}
