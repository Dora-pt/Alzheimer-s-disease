package com.adscale.service;

import com.adscale.common.BusinessException;
import com.adscale.entity.Scale;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 量表定义映射层：统一格式（规范化量表定义 scale-definition）与内部元数据 v1.8 双向转换。
 * 只支持线性题目子集；未支持的题型 / 结构硬失败（SCALE_DEF_FORMAT_UNSUPPORTED），不静默降级。
 */
@Component
public class ScaleDefinitionAdapter {

    public static final String ERR_CODE = "SCALE_DEF_FORMAT_UNSUPPORTED";

    private static final Map<String, String> NORMALIZED_TO_INTERNAL_TYPE = Map.of(
            "choice", "radio",
            "choices", "checkbox",
            "number", "number",
            "text", "text",
            "date", "date",
            "time", "time");

    private static final Map<String, String> INTERNAL_TO_NORMALIZED_TYPE = Map.of(
            "radio", "choice",
            "checkbox", "choices",
            "number", "number",
            "text", "text",
            "date", "date",
            "time", "time");

    private static final Map<String, Integer> PROVIDER_FILLER = Map.of(
            "patient", 1,
            "informant", 2,
            "staff", 3,
            "companion", 4);

    private static final Set<String> SUPPORTED_ROOT_KEYS = Set.of(
            "form_id", "kind", "title", "instructions", "option_sets", "sections", "content", "views", "flow");

    private static final Set<String> SUPPORTED_ITEM_KEYS = Set.of(
            "id", "type", "label", "section", "data_class", "purpose", "reuse", "required_at",
            "options", "unit", "min", "max", "decimals", "visible_when", "allow_missing",
            "quick_missing", "presentation", "format");

    private static final Set<String> SUPPORTED_OPTION_KEYS = Set.of("code", "label", "description", "missing_kind");

    private static final Set<String> UNSUPPORTED_WIDGETS = Set.of(
            "matrix", "timer", "trials", "hidden", "reference", "result");

    private static final Pattern SHOWIF_FORBIDDEN = Pattern.compile("eval|function|=>|<script|javascript:", Pattern.CASE_INSENSITIVE);

    private static final Pattern SHOWIF_TOKEN = Pattern.compile(
            "\\s*(&&|\\|\\||==|!=|<=|>=|[()<>]|'(?:[^'\\\\]|\\\\.)*'|\"(?:[^\"\\\\]|\\\\.)*\"|-?\\d+(?:\\.\\d+)?|[A-Za-z_][A-Za-z0-9_.]*)");

    public boolean isNormalized(Map<String, Object> definition) {
        return definition != null
                && definition.containsKey("form_id")
                && definition.containsKey("kind")
                && definition.containsKey("content")
                && definition.containsKey("flow");
    }

    /** 统一格式则转内部定义，否则原样返回。 */
    public Map<String, Object> apply(Map<String, Object> definition, Scale scale) {
        return isNormalized(definition) ? toInternal(definition, scale) : definition;
    }

    // ---------- 统一格式 -> 内部定义（v1.8） ----------

    public Map<String, Object> toInternal(Map<String, Object> normalized, Scale scale) {
        String formId = requireText(normalized.get("form_id"), "form_id");
        String title = requireText(normalized.get("title"), "title");
        if (!"scale".equals(normalized.get("kind"))) {
            fail("只支持 kind=scale（当前 kind=" + normalized.get("kind") + "）");
        }
        for (Map.Entry<String, Object> entry : normalized.entrySet()) {
            if (!SUPPORTED_ROOT_KEYS.contains(entry.getKey()) && hasNonEmpty(entry.getValue())) {
                fail("量表含不支持的字段 " + entry.getKey());
            }
        }
        if (hasNonEmpty(normalized.get("instructions"))) {
            fail("instructions 暂不支持");
        }
        validateViews(normalized.get("views"));
        validateFlow(normalized);
        String formToken = codeToken(formId);

        Map<String, List<Map<String, Object>>> optionSets = optionSets(normalized);
        List<Map<String, Object>> content = mapList(normalized.get("content"), "content");
        if (content.isEmpty()) {
            fail("content 为空，无法生成量表定义");
        }

        Map<String, String> idToCode = new LinkedHashMap<>();
        for (Map<String, Object> item : content) {
            String id = requireText(item.get("id"), "content[].id");
            if (idToCode.putIfAbsent(id, itemCode(formToken, id)) != null) {
                fail("题目标识重复：" + id);
            }
        }
        if (new HashSet<>(idToCode.values()).size() != idToCode.size()) {
            fail("题目标识归一后条目码重复");
        }

        List<Map<String, Object>> rawSections = mapList(normalized.get("sections"), "sections");
        Map<String, String> sectionTitles = new LinkedHashMap<>();
        for (Map<String, Object> raw : rawSections) {
            String sid = requireText(raw.get("id"), "sections[].id");
            String stitle = requireText(raw.get("title"), "sections[].title");
            if (sectionTitles.putIfAbsent(sid, stitle) != null) {
                fail("区段标识重复：" + sid);
            }
            if (hasNonEmpty(raw.get("provider_meta"))) {
                fail("区段 " + sid + " 的 provider_meta 暂不支持");
            }
        }

        Map<String, List<Map<String, Object>>> itemsBySection = new LinkedHashMap<>();
        for (Map<String, Object> rawItem : content) {
            String id = (String) rawItem.get("id");
            String sid = requireText(rawItem.get("section"), "题目 " + id + " 的 section");
            if (!sectionTitles.containsKey(sid)) {
                fail("题目 " + id + " 引用了未声明的区段 " + sid);
            }
            Map<String, Object> item = toInternalItem(rawItem, idToCode, optionSets);
            itemsBySection.computeIfAbsent(sid, k -> new ArrayList<>()).add(item);
        }

        List<Map<String, Object>> sections = new ArrayList<>();
        int total = 0;
        for (Map.Entry<String, String> entry : sectionTitles.entrySet()) {
            List<Map<String, Object>> items = itemsBySection.get(entry.getKey());
            if (items == null || items.isEmpty()) {
                continue;
            }
            Map<String, Object> section = new LinkedHashMap<>();
            section.put("code", entry.getKey());
            section.put("title", entry.getValue());
            section.put("items", items);
            sections.add(section);
            total += items.size();
        }
        if (sections.isEmpty()) {
            fail("没有可渲染的题目");
        }

        Map<String, Object> out = new LinkedHashMap<>();
        out.put("scaleCode", textOr(scale == null ? null : scale.getScaleCode(), toScaleCode(formId)));
        out.put("name", textOr(scale == null ? null : scale.getScaleName(), title));
        out.put("version", textOr(scale == null ? null : scale.getScaleVersion(), "1.0"));
        out.put("status", "active");
        out.put("category", categoryOf(scale));
        out.put("batch", 1);
        out.put("itemCount", total);
        if (scale != null && scale.getScoreMin() != null && scale.getScoreMax() != null) {
            Map<String, Object> range = new LinkedHashMap<>();
            range.put("min", scale.getScoreMin().doubleValue());
            range.put("max", scale.getScoreMax().doubleValue());
            out.put("scoreRange", range);
        }
        out.put("filler", resolveFiller(normalized));
        out.put("sections", sections);
        return out;
    }

    private Map<String, Object> toInternalItem(Map<String, Object> raw, Map<String, String> idToCode,
                                               Map<String, List<Map<String, Object>>> optionSets) {
        String id = requireText(raw.get("id"), "content[].id");
        String type = requireText(raw.get("type"), "题目 " + id + " 的 type");
        String internalType = NORMALIZED_TO_INTERNAL_TYPE.get(type);
        if (internalType == null) {
            fail("不支持题型 " + type + "（题目 " + id + "）");
        }
        String label = requireText(raw.get("label"), "题目 " + id + " 的 label");
        rejectUnsupportedItem(raw, id);

        String requiredAt = raw.get("required_at") == null
                ? "never"
                : requireText(raw.get("required_at"), "题目 " + id + " 的 required_at");
        boolean required;
        if ("task".equals(requiredAt) || "submit".equals(requiredAt)) {
            required = true;
        } else if ("never".equals(requiredAt)) {
            required = false;
        } else {
            fail("题目 " + id + " 的 required_at 非法：" + requiredAt);
            return null;
        }

        boolean choice = "radio".equals(internalType) || "checkbox".equals(internalType);
        if (choice && (raw.get("unit") != null || raw.get("min") != null
                || raw.get("max") != null || raw.get("decimals") != null)) {
            fail("题目 " + id + " 为选择题，不支持 unit/min/max/decimals");
        }

        Map<String, Object> out = new LinkedHashMap<>();
        out.put("code", idToCode.get(id));
        out.put("label", label);
        out.put("type", internalType);
        out.put("required", required);

        boolean allowNA = hasNonEmpty(raw.get("allow_missing")) || hasNonEmpty(raw.get("quick_missing"));
        if (choice) {
            List<Map<String, Object>> opts = resolveOptions(raw.get("options"), optionSets, id);
            if (opts.isEmpty()) {
                fail("题目 " + id + " 缺少 options");
            }
            List<Map<String, Object>> internalOptions = new ArrayList<>();
            Set<String> seen = new HashSet<>();
            for (Map<String, Object> opt : opts) {
                rejectUnsupportedOption(opt, "题目 " + id + " 的选项");
                String code = requireText(opt.get("code"), "题目 " + id + " 选项 code");
                String optLabel = requireText(opt.get("label"), "题目 " + id + " 选项 label");
                if (!seen.add(code)) {
                    fail("题目 " + id + " 选项码重复：" + code);
                }
                if (opt.get("missing_kind") != null) {
                    allowNA = true;
                }
                Map<String, Object> o = new LinkedHashMap<>();
                o.put("code", code);
                o.put("label", optLabel);
                internalOptions.add(o);
            }
            out.put("options", internalOptions);
        }
        if (raw.get("unit") != null) {
            out.put("unit", requireText(raw.get("unit"), "题目 " + id + " 的 unit"));
        }
        if (raw.get("min") != null) {
            out.put("min", toNumber(raw.get("min"), "题目 " + id + " 的 min"));
        }
        if (raw.get("max") != null) {
            out.put("max", toNumber(raw.get("max"), "题目 " + id + " 的 max"));
        }
        if (raw.get("decimals") != null) {
            out.put("decimals", toInt(raw.get("decimals"), "题目 " + id + " 的 decimals"));
        }
        if (raw.get("visible_when") != null) {
            String showIf = toShowIf(raw.get("visible_when"), idToCode, id, false);
            if (SHOWIF_FORBIDDEN.matcher(showIf).find()) {
                fail("题目 " + id + " 的条件表达式含保留片段");
            }
            out.put("showIf", showIf);
        }
        if (raw.get("format") != null) {
            String format = requireText(raw.get("format"), "题目 " + id + " 的 format");
            if (!List.of("phone", "id_number", "date").contains(format)) {
                fail("题目 " + id + " 的 format 不支持：" + format);
            }
            Map<String, Object> validation = new LinkedHashMap<>();
            validation.put("rule", "VR-03");
            out.put("validation", validation);
        }
        if (allowNA) {
            out.put("allowNA", true);
        }
        return out;
    }

    private static void rejectUnsupportedItem(Map<String, Object> raw, String id) {
        for (Map.Entry<String, Object> entry : raw.entrySet()) {
            if (!SUPPORTED_ITEM_KEYS.contains(entry.getKey()) && hasNonEmpty(entry.getValue())) {
                fail("题目 " + id + " 含不支持的字段 " + entry.getKey());
            }
        }
        if ("derived".equals(raw.get("purpose"))) {
            fail("题目 " + id + " 为派生计算题（purpose=derived），暂不支持");
        }
        Map<String, Object> presentation = asMap(raw.get("presentation"));
        if (presentation != null) {
            Object widget = presentation.get("widget");
            if (widget instanceof String w && UNSUPPORTED_WIDGETS.contains(w)) {
                fail("题目 " + id + " 的展示控件 " + w + " 暂不支持");
            }
        }
    }

    private static void rejectUnsupportedOption(Map<String, Object> opt, String path) {
        for (Map.Entry<String, Object> entry : opt.entrySet()) {
            if (!SUPPORTED_OPTION_KEYS.contains(entry.getKey()) && hasNonEmpty(entry.getValue())) {
                fail(path + "含不支持的字段 " + entry.getKey());
            }
        }
    }

    private static List<Map<String, Object>> resolveOptions(Object rawOptions,
                                                            Map<String, List<Map<String, Object>>> optionSets,
                                                            String id) {
        if (rawOptions instanceof String ref) {
            List<Map<String, Object>> opts = optionSets.get(ref);
            if (opts == null) {
                fail("题目 " + id + " 引用了不存在的选项集 " + ref);
            }
            return opts;
        }
        if (rawOptions instanceof List<?>) {
            return mapList(rawOptions, "题目 " + id + " 的 options");
        }
        fail("题目 " + id + " 缺少 options");
        return List.of();
    }

    private static Map<String, List<Map<String, Object>>> optionSets(Map<String, Object> normalized) {
        Object raw = normalized.get("option_sets");
        if (raw == null) {
            return Map.of();
        }
        Map<String, Object> sets = asMap(raw);
        if (sets == null) {
            fail("option_sets 必须是对象");
        }
        Map<String, List<Map<String, Object>>> out = new LinkedHashMap<>();
        for (Map.Entry<String, Object> entry : sets.entrySet()) {
            List<Map<String, Object>> opts = mapList(entry.getValue(), "option_sets." + entry.getKey());
            for (Map<String, Object> opt : opts) {
                rejectUnsupportedOption(opt, "选项集 " + entry.getKey() + " ");
            }
            out.put(entry.getKey(), opts);
        }
        return out;
    }

    private static void validateViews(Object raw) {
        if (raw == null) {
            return;
        }
        Map<String, Object> views = asMap(raw);
        if (views == null) {
            fail("views 必须是对象");
        }
        for (Map.Entry<String, Object> entry : views.entrySet()) {
            Map<String, Object> view = asMap(entry.getValue());
            if (view == null) {
                fail("views." + entry.getKey() + " 必须是对象");
            }
            for (String key : view.keySet()) {
                if (!List.of("title", "navigation", "content").contains(key)) {
                    fail("views." + entry.getKey() + " 含不支持的字段 " + key);
                }
            }
            Object content = view.get("content");
            if (content == null) {
                continue;
            }
            for (Map<String, Object> block : mapList(content, "views." + entry.getKey() + ".content")) {
                for (Map.Entry<String, Object> blockEntry : block.entrySet()) {
                    if (!"field".equals(blockEntry.getKey()) && hasNonEmpty(blockEntry.getValue())) {
                        fail("views." + entry.getKey() + " 的视图块含不支持的字段 " + blockEntry.getKey());
                    }
                }
                requireText(block.get("field"), "views." + entry.getKey() + " 的 field");
            }
        }
    }

    private static void validateFlow(Map<String, Object> normalized) {
        Map<String, Object> flow = asMap(normalized.get("flow"));
        if (flow == null) {
            fail("flow 必须是对象");
        }
        if (hasNonEmpty(flow.get("correction"))) {
            fail("flow.correction 暂不支持");
        }
        Object startRaw = flow.get("start");
        if (!(startRaw instanceof List<?> startList) || startList.size() != 1) {
            fail("flow.start 只支持单一入口");
        }
        List<?> startList = (List<?>) startRaw;
        Map<String, Object> nodes = asMap(flow.get("nodes"));
        if (nodes == null || nodes.isEmpty()) {
            fail("flow.nodes 不能为空");
        }
        String taskId = null;
        String endId = null;
        for (Map.Entry<String, Object> entry : nodes.entrySet()) {
            Map<String, Object> node = asMap(entry.getValue());
            if (node == null) {
                fail("flow.nodes." + entry.getKey() + " 必须是对象");
            }
            String type = requireText(node.get("type"), "flow.nodes." + entry.getKey() + ".type");
            if ("task".equals(type)) {
                if (taskId != null) {
                    fail("多阶段任务流程暂不支持");
                }
                taskId = entry.getKey();
            } else if ("end".equals(type)) {
                if (endId != null) {
                    fail("多个结束节点暂不支持");
                }
                endId = entry.getKey();
            } else {
                fail("流程节点类型 " + type + " 暂不支持");
            }
        }
        if (taskId == null || endId == null) {
            fail("流程必须包含一个 task 节点和一个 end 节点");
        }
        if (!taskId.equals(String.valueOf(startList.get(0)))) {
            fail("流程入口必须是任务节点");
        }

        Map<String, Object> task = asMap(nodes.get(taskId));
        for (Map.Entry<String, Object> entry : task.entrySet()) {
            if (!List.of("type", "title", "view", "actors", "read", "write", "actions", "read_reasons").contains(entry.getKey())
                    && hasNonEmpty(entry.getValue())) {
                fail("任务节点含不支持的字段 " + entry.getKey());
            }
        }
        if (hasNonEmpty(task.get("read")) || hasNonEmpty(task.get("read_reasons"))) {
            fail("任务节点的 read/read_reasons 暂不支持");
        }
        if (task.get("view") != null) {
            Map<String, Object> views = asMap(normalized.get("views"));
            if (views == null || !views.containsKey(String.valueOf(task.get("view")))) {
                fail("任务节点引用了不存在的视图 " + task.get("view"));
            }
        }
        Object actorsRaw = task.get("actors");
        if (!(actorsRaw instanceof List<?> actors) || actors.isEmpty()) {
            fail("任务节点缺少 actors");
        }
        List<?> actorList = (List<?>) actorsRaw;
        String provider = null;
        for (Object actorRaw : actorList) {
            Map<String, Object> actor = asMap(actorRaw);
            if (actor == null) {
                fail("actors 元素必须是对象");
            }
            for (String key : actor.keySet()) {
                if (!List.of("role", "as", "provider").contains(key)) {
                    fail("actors 含不支持的字段 " + key);
                }
            }
            requireText(actor.get("role"), "actors[].role");
            String as = requireText(actor.get("as"), "actors[].as");
            if (!List.of("self_answer", "proxy", "transcribe", "professional", "rating").contains(as)) {
                fail("actors[].as 不支持：" + as);
            }
            String p = requireText(actor.get("provider"), "actors[].provider");
            if (!PROVIDER_FILLER.containsKey(p)) {
                fail("未知 provider：" + p);
            }
            if (provider == null) {
                provider = p;
            } else if (!provider.equals(p)) {
                fail("多填写人流程暂不支持");
            }
        }

        Map<String, Object> actions = asMap(task.get("actions"));
        if (actions == null || !actions.containsKey("done")) {
            fail("任务节点缺少 actions.done");
        }
        for (String name : actions.keySet()) {
            if (!"done".equals(name)) {
                fail("动作 " + name + " 暂不支持");
            }
        }
        Map<String, Object> done = asMap(actions.get("done"));
        if (done == null) {
            fail("actions.done 必须是对象");
        }
        for (Map.Entry<String, Object> entry : done.entrySet()) {
            if (!List.of("label", "validate", "to").contains(entry.getKey()) && hasNonEmpty(entry.getValue())) {
                fail("actions.done 含不支持的字段 " + entry.getKey());
            }
        }
        requireText(done.get("label"), "actions.done.label");
        Object toRaw = done.get("to");
        if (!(toRaw instanceof List<?> toList) || toList.size() != 1 || !endId.equals(String.valueOf(toList.get(0)))) {
            fail("actions.done.to 必须只指向结束节点");
        }

        Map<String, Object> end = asMap(nodes.get(endId));
        for (Map.Entry<String, Object> entry : end.entrySet()) {
            if (!List.of("type", "outcome", "validate", "cancel_remaining").contains(entry.getKey())
                    && hasNonEmpty(entry.getValue())) {
                fail("结束节点含不支持的字段 " + entry.getKey());
            }
        }
        if (!"submit".equals(end.get("outcome"))) {
            fail("仅支持 outcome=submit 的结束节点");
        }
        if (Boolean.TRUE.equals(end.get("cancel_remaining"))) {
            fail("cancel_remaining=true 暂不支持");
        }
    }

    // ---------- visible_when -> showIf ----------

    private String toShowIf(Object raw, Map<String, String> idToCode, String itemId, boolean negate) {
        Map<String, Object> expr = asMap(raw);
        if (expr == null) {
            fail("题目 " + itemId + " 的 visible_when 不是表达式对象");
        }
        String op = requireText(expr.get("op"), "题目 " + itemId + " 的 visible_when.op");
        switch (op) {
            case "eq", "ne", "lt", "lte", "gt", "gte" -> {
                List<Object> args = argList(expr, itemId);
                if (args.size() != 2) {
                    fail("题目 " + itemId + " 的比较表达式需要两个参数");
                }
                String ident = fieldRef(args.get(0), idToCode, itemId);
                String literal = literalOf(args.get(1), itemId);
                String symbol = switch (op) {
                    case "eq" -> "==";
                    case "ne" -> "!=";
                    case "lt" -> "<";
                    case "lte" -> "<=";
                    case "gt" -> ">";
                    default -> ">=";
                };
                if (negate) {
                    symbol = negateSymbol(symbol);
                }
                return ident + " " + symbol + " " + literal;
            }
            case "all", "any" -> {
                boolean and = "all".equals(op);
                if (negate) {
                    and = !and;
                }
                List<Object> args = argList(expr, itemId);
                if (args.isEmpty()) {
                    fail("题目 " + itemId + " 的 " + op + " 没有参数");
                }
                List<String> parts = new ArrayList<>();
                for (Object arg : args) {
                    parts.add(toShowIf(arg, idToCode, itemId, negate));
                }
                return "(" + String.join(and ? " && " : " || ", parts) + ")";
            }
            case "not" -> {
                List<Object> args = argList(expr, itemId);
                if (args.size() != 1) {
                    fail("题目 " + itemId + " 的 not 需要一个参数");
                }
                return toShowIf(args.get(0), idToCode, itemId, !negate);
            }
            case "answered" -> {
                List<Object> args = argList(expr, itemId);
                if (args.size() != 1) {
                    fail("题目 " + itemId + " 的 answered 需要一个参数");
                }
                String ident = fieldRef(args.get(0), idToCode, itemId);
                return ident + (negate ? " == null" : " != null");
            }
            case "missing" -> {
                if (expr.get("kind") != null) {
                    fail("题目 " + itemId + " 的 missing(kind) 暂不支持");
                }
                List<Object> args = argList(expr, itemId);
                if (args.size() != 1) {
                    fail("题目 " + itemId + " 的 missing 需要一个参数");
                }
                String ident = fieldRef(args.get(0), idToCode, itemId);
                return ident + (negate ? " != null" : " == null");
            }
            default -> fail("题目 " + itemId + " 的 visible_when 运算符 " + op + " 暂不支持");
        }
        return "";
    }

    private static String negateSymbol(String symbol) {
        return switch (symbol) {
            case "==" -> "!=";
            case "!=" -> "==";
            case "<" -> ">=";
            case "<=" -> ">";
            case ">" -> "<=";
            default -> "<";
        };
    }

    @SuppressWarnings("unchecked")
    private static List<Object> argList(Map<String, Object> expr, String itemId) {
        Object args = expr.get("args");
        if (!(args instanceof List<?> list)) {
            fail("题目 " + itemId + " 的表达式缺少 args");
        }
        return (List<Object>) args;
    }

    private static String fieldRef(Object raw, Map<String, String> idToCode, String itemId) {
        Map<String, Object> expr = asMap(raw);
        if (expr == null || !"ref".equals(expr.get("op"))) {
            fail("题目 " + itemId + " 的条件引用必须是 ref");
        }
        String field = requireText(expr.get("field"), "题目 " + itemId + " 的 ref.field");
        for (String prefix : List.of("self.", "root.")) {
            if (field.startsWith(prefix)) {
                field = field.substring(prefix.length());
                break;
            }
        }
        if (field.startsWith("parent.")) {
            fail("题目 " + itemId + " 的条件引用不支持 parent 作用域");
        }
        String code = idToCode.get(field);
        if (code == null) {
            fail("题目 " + itemId + " 的条件引用不存在字段 " + field);
        }
        return code;
    }

    private static String literalOf(Object raw, String itemId) {
        Map<String, Object> expr = asMap(raw);
        if (expr == null) {
            fail("题目 " + itemId + " 的比较值不是表达式对象");
        }
        String op = String.valueOf(expr.get("op"));
        if ("number".equals(op)) {
            Object value = expr.get("value");
            if (value instanceof Number n) {
                double d = n.doubleValue();
                return d == Math.rint(d) ? String.valueOf((long) d) : String.valueOf(d);
            }
            if (value instanceof String s) {
                try {
                    double d = Double.parseDouble(s.trim());
                    return d == Math.rint(d) ? String.valueOf((long) d) : String.valueOf(d);
                } catch (NumberFormatException ignored) {
                    fail("题目 " + itemId + " 的数值字面量非法：" + s);
                }
            }
            fail("题目 " + itemId + " 的数值字面量非法");
        }
        if ("text".equals(op)) {
            Object value = expr.get("value");
            if (!(value instanceof String text)) {
                fail("题目 " + itemId + " 的文本字面量非法");
                return "";
            }
            if (text.contains("'") || text.contains("\\") || text.contains("\n") || text.contains("\r")) {
                fail("题目 " + itemId + " 的文本字面量含不支持的字符");
            }
            return "'" + text + "'";
        }
        fail("题目 " + itemId + " 的比较值仅支持 number/text 字面量");
        return "";
    }

    // ---------- 内部定义 -> 统一格式 ----------

    public Map<String, Object> toNormalized(Map<String, Object> internal) {
        String scaleCode = requireText(internal.get("scaleCode"), "scaleCode");
        String name = requireText(internal.get("name"), "name");
        List<Map<String, Object>> rawSections = mapList(internal.get("sections"), "sections");
        if (rawSections.isEmpty()) {
            fail("sections 为空");
        }

        List<Map<String, Object>> sections = new ArrayList<>();
        List<Map<String, Object>> content = new ArrayList<>();
        List<Map<String, Object>> viewBlocks = new ArrayList<>();
        List<String> sectionIds = new ArrayList<>();
        Set<String> itemCodes = new HashSet<>();

        for (Map<String, Object> rawSection : rawSections) {
            String sCode = requireText(rawSection.get("code"), "section.code");
            String sTitle = requireText(rawSection.get("title"), "section.title");
            if (!sectionIds.contains(sCode)) {
                Map<String, Object> section = new LinkedHashMap<>();
                section.put("id", sCode);
                section.put("title", sTitle);
                sections.add(section);
                sectionIds.add(sCode);
            }
            Object layout = rawSection.get("layout");
            if (layout instanceof Map<?, ?> layoutMap && !layoutMap.isEmpty()) {
                fail("区段 " + sCode + " 含表格版式，统一格式暂不支持导出");
            }
            List<Map<String, Object>> items = mapList(rawSection.get("items"), "section " + sCode + " items");
            for (Map<String, Object> item : items) {
                Map<String, Object> normalizedItem = toNormalizedItem(item, sCode, itemCodes);
                content.add(normalizedItem);
                Map<String, Object> block = new LinkedHashMap<>();
                block.put("field", normalizedItem.get("id"));
                viewBlocks.add(block);
            }
        }
        if (content.isEmpty()) {
            fail("没有可导出的题目");
        }

        Map<String, Object> view = new LinkedHashMap<>();
        view.put("title", "填写量表");
        view.put("navigation", "continuous");
        view.put("content", viewBlocks);

        Map<String, Object> action = new LinkedHashMap<>();
        action.put("label", "提交");
        action.put("validate", sectionIds);
        action.put("to", List.of("end"));

        Map<String, Object> task = new LinkedHashMap<>();
        task.put("type", "task");
        task.put("title", "填写量表");
        task.put("view", "fill");
        task.put("actors", List.of(Map.of("role", "assessor", "as", "professional", "provider", "staff")));
        task.put("read", List.of());
        task.put("write", sectionIds);
        task.put("actions", Map.of("done", action));

        Map<String, Object> end = new LinkedHashMap<>();
        end.put("type", "end");
        end.put("outcome", "submit");
        end.put("validate", sectionIds);

        Map<String, Object> nodes = new LinkedHashMap<>();
        nodes.put("fill", task);
        nodes.put("end", end);
        Map<String, Object> flow = new LinkedHashMap<>();
        flow.put("start", List.of("fill"));
        flow.put("nodes", nodes);

        Map<String, Object> out = new LinkedHashMap<>();
        out.put("form_id", scaleCode);
        out.put("kind", "scale");
        out.put("title", name);
        out.put("instructions", List.of());
        out.put("option_sets", Map.of());
        out.put("sections", sections);
        out.put("content", content);
        out.put("views", Map.of("fill", view));
        out.put("flow", flow);
        return out;
    }

    private Map<String, Object> toNormalizedItem(Map<String, Object> item, String sectionId, Set<String> itemCodes) {
        String code = requireText(item.get("code"), "item.code");
        if (!itemCodes.add(code)) {
            fail("条目码重复：" + code);
        }
        String type = requireText(item.get("type"), "条目 " + code + " 的 type");
        String normalizedType = INTERNAL_TO_NORMALIZED_TYPE.get(type);
        if (normalizedType == null) {
            fail("题型 " + type + " 暂不支持导出为统一格式（条目 " + code + "）");
        }
        if (item.get("plugin") != null || item.get("pluginConfig") != null) {
            fail("条目 " + code + " 使用了插件，统一格式暂不支持导出");
        }
        if (hasNonEmpty(item.get("scoring"))) {
            fail("条目 " + code + " 含计分规则，统一格式暂不支持导出");
        }

        Map<String, Object> out = new LinkedHashMap<>();
        out.put("id", code);
        out.put("type", normalizedType);
        out.put("label", requireText(item.get("label"), "条目 " + code + " 的 label"));
        out.put("section", sectionId);
        out.put("data_class", "structured");
        out.put("purpose", "response");
        out.put("reuse", "never");
        out.put("required_at", Boolean.TRUE.equals(item.get("required")) ? "task" : "never");

        if ("radio".equals(type) || "checkbox".equals(type)) {
            List<Map<String, Object>> opts = mapList(item.get("options"), "条目 " + code + " 的 options");
            List<Map<String, Object>> normalizedOptions = new ArrayList<>();
            for (Map<String, Object> opt : opts) {
                Map<String, Object> o = new LinkedHashMap<>();
                o.put("code", requireText(opt.get("code"), "条目 " + code + " 选项 code"));
                o.put("label", requireText(opt.get("label"), "条目 " + code + " 选项 label"));
                normalizedOptions.add(o);
            }
            out.put("options", normalizedOptions);
        }
        if (item.get("unit") != null) {
            out.put("unit", item.get("unit"));
        }
        if (item.get("min") != null) {
            out.put("min", item.get("min"));
        }
        if (item.get("max") != null) {
            out.put("max", item.get("max"));
        }
        if (item.get("decimals") != null) {
            out.put("decimals", item.get("decimals"));
        }
        if (Boolean.TRUE.equals(item.get("allowNA"))) {
            out.put("allow_missing", List.of("not_applicable"));
        }
        if (item.get("showIf") instanceof String showIf && !showIf.isBlank()) {
            out.put("visible_when", parseShowIf(showIf, code));
        }
        Map<String, Object> validation = asMap(item.get("validation"));
        if (validation != null && validation.get("rule") != null) {
            String format = formatOf(String.valueOf(validation.get("rule")), code);
            if (format != null) {
                out.put("format", format);
            }
        }
        return out;
    }

    private static String formatOf(String rule, String code) {
        if (!"VR-03".equals(rule)) {
            return null;
        }
        String upper = code.toUpperCase(Locale.ROOT);
        if (upper.contains("PHONE")) {
            return "phone";
        }
        if (upper.contains("ID")) {
            return "id_number";
        }
        return null;
    }

    // ---------- showIf -> visible_when ----------

    private Map<String, Object> parseShowIf(String expr, String itemCode) {
        List<String> tokens = new ArrayList<>();
        Matcher matcher = SHOWIF_TOKEN.matcher(expr);
        int last = 0;
        while (matcher.find()) {
            if (!expr.substring(last, matcher.start()).isBlank()) {
                fail("showIf 含无法识别片段（条目 " + itemCode + "）");
            }
            tokens.add(matcher.group(1));
            last = matcher.end();
        }
        if (!expr.substring(last).isBlank()) {
            fail("showIf 含无法识别片段（条目 " + itemCode + "）");
        }
        int[] pos = {0};
        Map<String, Object> result = parseShowIfOr(tokens, pos, itemCode);
        if (pos[0] != tokens.size()) {
            fail("showIf 有多余内容（条目 " + itemCode + "）");
        }
        return result;
    }

    private Map<String, Object> parseShowIfOr(List<String> tokens, int[] pos, String itemCode) {
        List<Map<String, Object>> parts = new ArrayList<>();
        parts.add(parseShowIfAnd(tokens, pos, itemCode));
        while (pos[0] < tokens.size() && "||".equals(tokens.get(pos[0]))) {
            pos[0]++;
            parts.add(parseShowIfAnd(tokens, pos, itemCode));
        }
        if (parts.size() == 1) {
            return parts.get(0);
        }
        Map<String, Object> e = new LinkedHashMap<>();
        e.put("op", "any");
        e.put("args", parts);
        return e;
    }

    private Map<String, Object> parseShowIfAnd(List<String> tokens, int[] pos, String itemCode) {
        List<Map<String, Object>> parts = new ArrayList<>();
        parts.add(parseShowIfPrimary(tokens, pos, itemCode));
        while (pos[0] < tokens.size() && "&&".equals(tokens.get(pos[0]))) {
            pos[0]++;
            parts.add(parseShowIfPrimary(tokens, pos, itemCode));
        }
        if (parts.size() == 1) {
            return parts.get(0);
        }
        Map<String, Object> e = new LinkedHashMap<>();
        e.put("op", "all");
        e.put("args", parts);
        return e;
    }

    private Map<String, Object> parseShowIfPrimary(List<String> tokens, int[] pos, String itemCode) {
        if (pos[0] >= tokens.size()) {
            fail("showIf 表达式不完整（条目 " + itemCode + "）");
        }
        String token = tokens.get(pos[0]);
        if ("(".equals(token)) {
            pos[0]++;
            Map<String, Object> inner = parseShowIfOr(tokens, pos, itemCode);
            if (pos[0] >= tokens.size() || !")".equals(tokens.get(pos[0]))) {
                fail("showIf 括号不匹配（条目 " + itemCode + "）");
            }
            pos[0]++;
            return inner;
        }
        if (!token.matches("[A-Za-z_][A-Za-z0-9_.]*")) {
            fail("showIf 期望条目码（条目 " + itemCode + "）");
        }
        String field = token;
        pos[0]++;
        if (pos[0] >= tokens.size()) {
            fail("showIf 缺少比较运算符（条目 " + itemCode + "）");
        }
        String op = tokens.get(pos[0]);
        if (!List.of("==", "!=", "<", "<=", ">", ">=").contains(op)) {
            fail("showIf 期望比较运算符（条目 " + itemCode + "）");
        }
        pos[0]++;
        if (pos[0] >= tokens.size()) {
            fail("showIf 缺少比较值（条目 " + itemCode + "）");
        }
        String literal = tokens.get(pos[0]);
        pos[0]++;

        if ("null".equals(literal)) {
            if (!"==".equals(op) && !"!=".equals(op)) {
                fail("showIf 的 null 只支持 ==/!=");
            }
            Map<String, Object> e = new LinkedHashMap<>();
            e.put("op", "!=".equals(op) ? "answered" : "missing");
            e.put("args", List.of(refExpr(field)));
            return e;
        }
        Map<String, Object> literalExpr;
        if (literal.startsWith("'") || literal.startsWith("\"")) {
            literalExpr = new LinkedHashMap<>();
            literalExpr.put("op", "text");
            literalExpr.put("value", literal.substring(1, literal.length() - 1));
        } else if (literal.matches("-?\\d+(?:\\.\\d+)?")) {
            literalExpr = new LinkedHashMap<>();
            literalExpr.put("op", "number");
            literalExpr.put("value", literal.contains(".") ? (Object) Double.parseDouble(literal) : (Object) Long.parseLong(literal));
        } else {
            fail("showIf 比较值必须是字面量（条目 " + itemCode + "）");
            return null;
        }
        String normalizedOp = switch (op) {
            case "==" -> "eq";
            case "!=" -> "ne";
            case "<" -> "lt";
            case "<=" -> "lte";
            case ">" -> "gt";
            default -> "gte";
        };
        Map<String, Object> e = new LinkedHashMap<>();
        e.put("op", normalizedOp);
        e.put("args", List.of(refExpr(field), literalExpr));
        return e;
    }

    private static Map<String, Object> refExpr(String field) {
        Map<String, Object> e = new LinkedHashMap<>();
        e.put("op", "ref");
        e.put("field", field);
        return e;
    }

    // ---------- 公共工具 ----------

    private static int resolveFiller(Map<String, Object> normalized) {
        Map<String, Object> flow = asMap(normalized.get("flow"));
        if (flow == null) {
            return 1;
        }
        Object start = flow.get("start");
        if (!(start instanceof List<?> list) || list.isEmpty()) {
            return 1;
        }
        Map<String, Object> nodes = asMap(flow.get("nodes"));
        if (nodes == null) {
            return 1;
        }
        Map<String, Object> node = asMap(nodes.get(String.valueOf(list.get(0))));
        if (node == null) {
            return 1;
        }
        Object actors = node.get("actors");
        if (!(actors instanceof List<?> actorList) || actorList.isEmpty()) {
            return 1;
        }
        Map<String, Object> actor = asMap(actorList.get(0));
        if (actor == null) {
            return 1;
        }
        Object provider = actor.get("provider");
        return provider instanceof String p ? PROVIDER_FILLER.getOrDefault(p, 1) : 1;
    }

    private static int categoryOf(Scale scale) {
        if (scale != null && scale.getCategory() != null
                && scale.getCategory() >= 1 && scale.getCategory() <= 7) {
            return scale.getCategory();
        }
        return 1;
    }

    private static String codeToken(String raw) {
        String token = raw.toUpperCase(Locale.ROOT).replaceAll("[^A-Z0-9]+", "");
        if (token.isEmpty()) {
            fail("form_id 无法生成条目码前缀：" + raw);
        }
        if (!Character.isLetter(token.charAt(0))) {
            token = "F" + token;
        }
        return token;
    }

    private static String itemCode(String formToken, String id) {
        String segment = id.toUpperCase(Locale.ROOT).replaceAll("[^A-Z0-9]+", "");
        if (segment.isEmpty()) {
            fail("题目标识无法生成条目码：" + id);
        }
        return formToken + "." + segment;
    }

    private static String toScaleCode(String formId) {
        String code = formId.toUpperCase(Locale.ROOT)
                .replaceAll("[^A-Z0-9]+", "-")
                .replaceAll("^-+", "")
                .replaceAll("-+$", "");
        if (code.isEmpty()) {
            fail("form_id 无法生成 scaleCode：" + formId);
        }
        if (!Character.isLetter(code.charAt(0))) {
            code = "S-" + code;
        }
        return code;
    }

    private static String textOr(String preferred, String fallback) {
        return preferred != null && !preferred.isBlank() ? preferred : fallback;
    }

    private static String requireText(Object value, String path) {
        if (!(value instanceof String text) || text.isBlank()) {
            fail("缺少 " + path);
            return "";
        }
        return text;
    }

    @SuppressWarnings("unchecked")
    private static Map<String, Object> asMap(Object value) {
        return value instanceof Map<?, ?> map ? (Map<String, Object>) map : null;
    }

    private static List<Map<String, Object>> mapList(Object value, String path) {
        if (!(value instanceof List<?> list)) {
            fail(path + " 必须是数组");
            return List.of();
        }
        List<Map<String, Object>> out = new ArrayList<>();
        for (Object element : list) {
            Map<String, Object> map = asMap(element);
            if (map == null) {
                fail(path + " 的元素必须是对象");
            }
            out.add(map);
        }
        return out;
    }

    private static boolean hasNonEmpty(Object value) {
        if (value == null) {
            return false;
        }
        if (value instanceof List<?> list) {
            return !list.isEmpty();
        }
        if (value instanceof Map<?, ?> map) {
            return !map.isEmpty();
        }
        if (value instanceof String text) {
            return !text.isBlank();
        }
        return true;
    }

    private static double toNumber(Object value, String path) {
        if (value instanceof Number number) {
            return number.doubleValue();
        }
        if (value instanceof String text) {
            try {
                return Double.parseDouble(text.trim());
            } catch (NumberFormatException ignored) {
                // fall through
            }
        }
        fail(path + " 必须是数字");
        return 0;
    }

    private static int toInt(Object value, String path) {
        double number = toNumber(value, path);
        if (number != Math.rint(number)) {
            fail(path + " 必须是整数");
        }
        return (int) number;
    }

    private static void fail(String message) {
        throw BusinessException.badRequest(ERR_CODE, "统一量表定义不支持：" + message);
    }
}
