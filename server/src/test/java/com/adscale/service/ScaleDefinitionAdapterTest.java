package com.adscale.service;

import com.adscale.common.BusinessException;
import com.adscale.entity.Scale;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class ScaleDefinitionAdapterTest {

    private final ScaleDefinitionAdapter adapter = new ScaleDefinitionAdapter();
    private final ObjectMapper om = new ObjectMapper();

    private static final String SIMPLE_SCALE = """
            {
              "form_id": "mini_check", "kind": "scale", "title": "小量表", "instructions": [], "option_sets": {},
              "sections": [{"id": "s1", "title": "第一部分"}],
              "content": [
                {"id": "q1", "type": "choice", "label": "问题一", "section": "s1", "data_class": "structured",
                 "purpose": "response", "reuse": "never", "required_at": "task",
                 "options": [{"code": "0", "label": "否"}, {"code": "1", "label": "是"}]}
              ],
              "views": {"fill": {"title": "填写", "navigation": "continuous", "content": [{"field": "q1"}]}},
              "flow": {"start": ["answer"], "nodes": {
                "answer": {"type": "task", "title": "填写", "view": "fill",
                  "actors": [{"role": "patient", "as": "self_answer", "provider": "patient"}],
                  "read": [], "write": ["s1"],
                  "actions": {"done": {"label": "提交", "validate": ["s1"], "to": ["end"]}}},
                "end": {"type": "end", "outcome": "submit", "validate": ["s1"]}}}
            }
            """;

    private static final String INTERNAL_SCALE = """
            {
              "scaleCode": "SCD-A", "name": "主观认知下降", "version": "1.0", "status": "active",
              "category": 1, "batch": 1, "itemCount": 3, "filler": 1,
              "sections": [
                {"code": "S1", "title": "第一部分", "items": [
                  {"code": "SCD.Q1", "label": "是否感觉记忆力下降", "type": "radio", "required": true,
                   "options": [{"code": "1", "label": "是", "score": 1}, {"code": "0", "label": "否", "score": 0}]},
                  {"code": "SCD.PHONE1", "label": "联系电话", "type": "text", "required": false,
                   "showIf": "SCD.Q1 == '1'", "validation": {"rule": "VR-03"}}
                ]},
                {"code": "S2", "title": "第二部分", "items": [
                  {"code": "SCD.Q2", "label": "受教育年限", "type": "number", "required": false,
                   "unit": "年", "min": 0, "max": 30, "decimals": 0, "allowNA": true}
                ]}
              ]
            }
            """;

    @Test
    void mapsLinearSubsetToInternalDefinition() {
        String src = """
                {
                  "form_id": "demo_scale", "kind": "scale", "title": "示例量表", "instructions": [],
                  "option_sets": {"yesno": [
                    {"code": "0", "label": "否"},
                    {"code": "1", "label": "是"},
                    {"code": "98", "label": "无法回答", "missing_kind": "not_tested"}
                  ]},
                  "sections": [{"id": "s1", "title": "第一部分"}, {"id": "s2", "title": "第二部分"}],
                  "content": [
                    {"id": "q1", "type": "choice", "label": "问题一", "section": "s1", "data_class": "structured",
                     "purpose": "response", "reuse": "never", "required_at": "task", "options": "yesno",
                     "allow_missing": ["not_tested"]},
                    {"id": "q2", "type": "number", "label": "数量", "section": "s1", "data_class": "structured",
                     "purpose": "response", "reuse": "never", "required_at": "never", "min": 0, "max": 10,
                     "decimals": 0, "unit": "分"},
                    {"id": "q3", "type": "text", "label": "手机号", "section": "s2", "data_class": "contact",
                     "purpose": "response", "reuse": "never", "required_at": "submit", "format": "phone",
                     "visible_when": {"op": "all", "args": [
                       {"op": "ne", "args": [{"op": "ref", "field": "q1"}, {"op": "text", "value": "0"}]},
                       {"op": "answered", "args": [{"op": "ref", "field": "self.q2"}]}
                     ]}},
                    {"id": "q4", "type": "choices", "label": "多选", "section": "s2", "data_class": "structured",
                     "purpose": "response", "reuse": "never", "required_at": "never",
                     "options": [{"code": "a", "label": "甲"}, {"code": "b", "label": "乙"}],
                     "visible_when": {"op": "not", "args": [{"op": "gt", "args": [
                       {"op": "ref", "field": "q2"}, {"op": "number", "value": 3}]}]}}
                  ],
                  "views": {"fill": {"title": "填写", "navigation": "continuous",
                    "content": [{"field": "q1"}, {"field": "q2"}, {"field": "q3"}, {"field": "q4"}]}},
                  "flow": {"start": ["answer"], "nodes": {
                    "answer": {"type": "task", "title": "填写", "view": "fill",
                      "actors": [{"role": "rater", "as": "professional", "provider": "staff"}],
                      "read": [], "write": ["s1", "s2"],
                      "actions": {"done": {"label": "提交", "validate": ["s1", "s2"], "to": ["end"]}}},
                    "end": {"type": "end", "outcome": "submit", "validate": ["s1", "s2"]}}}
                }
                """;
        Map<String, Object> def = adapter.toInternal(json(src), null);

        assertThat(def).containsEntry("scaleCode", "DEMO-SCALE")
                .containsEntry("name", "示例量表")
                .containsEntry("version", "1.0")
                .containsEntry("status", "active")
                .containsEntry("category", 1)
                .containsEntry("batch", 1)
                .containsEntry("itemCount", 4)
                .containsEntry("filler", 3)
                .doesNotContainKey("scoreRange");

        List<Map<String, Object>> sections = sections(def);
        assertThat(sections).hasSize(2);
        assertThat(sections.get(0)).containsEntry("code", "s1").containsEntry("title", "第一部分");
        List<Map<String, Object>> s1 = items(sections.get(0));
        List<Map<String, Object>> s2 = items(sections.get(1));
        assertThat(s1).hasSize(2);
        assertThat(s2).hasSize(2);

        Map<String, Object> q1 = s1.get(0);
        assertThat(q1).containsEntry("code", "DEMOSCALE.Q1").containsEntry("type", "radio")
                .containsEntry("required", true).containsEntry("allowNA", true);
        assertThat(options(q1)).extracting(o -> o.get("code")).containsExactly("0", "1", "98");
        assertThat(options(q1).get(0)).doesNotContainKey("score");

        Map<String, Object> q2 = s1.get(1);
        assertThat(q2).containsEntry("code", "DEMOSCALE.Q2").containsEntry("type", "number")
                .containsEntry("required", false).containsEntry("unit", "分").containsEntry("decimals", 0);
        assertThat(q2.get("min")).isEqualTo(0.0);
        assertThat(q2.get("max")).isEqualTo(10.0);
        assertThat(q2).doesNotContainKey("allowNA");

        Map<String, Object> q3 = s2.get(0);
        assertThat(q3).containsEntry("code", "DEMOSCALE.Q3").containsEntry("type", "text")
                .containsEntry("required", true)
                .containsEntry("showIf", "(DEMOSCALE.Q1 != '0' && DEMOSCALE.Q2 != null)");
        assertThat(map(q3.get("validation"))).containsEntry("rule", "VR-03");

        Map<String, Object> q4 = s2.get(1);
        assertThat(q4).containsEntry("code", "DEMOSCALE.Q4").containsEntry("type", "checkbox")
                .containsEntry("showIf", "DEMOSCALE.Q2 <= 3");
        assertThat(options(q4)).extracting(o -> o.get("code")).containsExactly("a", "b");
    }

    @Test
    void usesScaleEntityMetadataAndPatientFillerWhenPresent() {
        Scale scale = new Scale();
        scale.setScaleCode("MMSE");
        scale.setScaleName("简易智能状态检查");
        scale.setScaleVersion("2.0");
        scale.setCategory(2);
        scale.setScoreMin(new BigDecimal("0"));
        scale.setScoreMax(new BigDecimal("30"));

        Map<String, Object> def = adapter.toInternal(json(SIMPLE_SCALE), scale);

        assertThat(def).containsEntry("scaleCode", "MMSE").containsEntry("name", "简易智能状态检查")
                .containsEntry("version", "2.0").containsEntry("category", 2).containsEntry("filler", 1);
        assertThat(map(def.get("scoreRange"))).containsEntry("min", 0.0).containsEntry("max", 30.0);
        assertThat(sections(def).get(0)).containsEntry("code", "s1");
        assertThat(items(sections(def).get(0)).get(0)).containsEntry("code", "MINICHECK.Q1");
    }

    @Test
    void applyLeavesInternalDefinitionUntouched() {
        Map<String, Object> internal = json(INTERNAL_SCALE);
        assertThat(adapter.isNormalized(internal)).isFalse();
        assertThat(adapter.apply(internal, null)).isSameAs(internal);
    }

    @Test
    void rejectsUnsupportedConstructsHard() {
        assertUnsupported(SIMPLE_SCALE.replace("\"type\": \"choice\"", "\"type\": \"repeat\""));
        assertUnsupported(SIMPLE_SCALE.replace("\"required_at\": \"task\",",
                "\"required_at\": \"task\", \"presentation\": {\"widget\": \"matrix\"},"));
        assertUnsupported(SIMPLE_SCALE.replace(
                "\"options\": [{\"code\": \"0\", \"label\": \"否\"}, {\"code\": \"1\", \"label\": \"是\"}]",
                "\"options\": \"absent\""));
        assertUnsupported(SIMPLE_SCALE.replace("\"required_at\": \"task\",",
                "\"required_at\": \"task\", \"visible_when\": {\"op\": \"eq\", \"args\": [{\"op\": \"ref\", \"field\": \"nope\"}, {\"op\": \"text\", \"value\": \"1\"}]},"));
        assertUnsupported(SIMPLE_SCALE.replace("\"nodes\": {", "\"nodes\": {\"route\": {\"type\": \"gateway\"},"));
        assertUnsupported(SIMPLE_SCALE.replace("\"instructions\": []",
                "\"instructions\": [{\"audience\": [\"staff\"], \"text\": \"开场白\"}]"));
        assertUnsupported(SIMPLE_SCALE.replace("\"required_at\": \"task\",",
                "\"required_at\": \"task\", \"help\": \"提示文字\","));
        assertUnsupported(SIMPLE_SCALE.replace("{\"code\": \"0\", \"label\": \"否\"}",
                "{\"code\": \"0\", \"label\": \"否\", \"visible_when\": {\"op\": \"eq\", \"args\": [{\"op\": \"ref\", \"field\": \"q1\"}, {\"op\": \"text\", \"value\": \"1\"}]}}"));
        assertUnsupported(SIMPLE_SCALE.replace("\"purpose\": \"response\"", "\"purpose\": \"derived\""));
        assertUnsupported(SIMPLE_SCALE.replace("\"kind\": \"scale\"", "\"kind\": \"profile\""));
        assertUnsupported(SIMPLE_SCALE.replace("\"form_id\": \"mini_check\"", "\"form_id\": \"eval_check\"")
                .replace("\"required_at\": \"task\",",
                        "\"required_at\": \"task\", \"visible_when\": {\"op\": \"eq\", \"args\": [{\"op\": \"ref\", \"field\": \"q1\"}, {\"op\": \"text\", \"value\": \"1\"}]},"));
    }

    @Test
    void roundTripsInternalDefinitionThroughNormalizedFormat() {
        Map<String, Object> internal = json(INTERNAL_SCALE);
        Map<String, Object> normalized = adapter.toNormalized(internal);

        assertThat(normalized).containsEntry("form_id", "SCD-A").containsEntry("kind", "scale")
                .containsEntry("title", "主观认知下降");
        assertThat(adapter.isNormalized(normalized)).isTrue();
        List<Map<String, Object>> sections = list(normalized.get("sections"));
        assertThat(sections).extracting(m -> m.get("id")).containsExactly("S1", "S2");
        assertThat(sections).extracting(m -> m.get("title")).containsExactly("第一部分", "第二部分");

        List<Map<String, Object>> content = list(normalized.get("content"));
        assertThat(content).extracting(m -> m.get("id")).containsExactly("SCD.Q1", "SCD.PHONE1", "SCD.Q2");
        Map<String, Object> q1 = content.get(0);
        assertThat(q1).containsEntry("type", "choice").containsEntry("required_at", "task")
                .containsEntry("data_class", "structured").containsEntry("purpose", "response")
                .containsEntry("reuse", "never");
        assertThat(list(q1.get("options"))).extracting(o -> o.get("code")).containsExactly("1", "0");
        assertThat(list(q1.get("options")).get(0)).doesNotContainKey("score");

        Map<String, Object> phone = content.get(1);
        assertThat(phone).containsEntry("type", "text").containsEntry("format", "phone")
                .containsEntry("required_at", "never");
        Map<String, Object> eq = map(phone.get("visible_when"));
        assertThat(eq).containsEntry("op", "eq");
        List<Map<String, Object>> eqArgs = list(eq.get("args"));
        assertThat(eqArgs.get(0)).containsEntry("op", "ref").containsEntry("field", "SCD.Q1");
        assertThat(eqArgs.get(1)).containsEntry("op", "text").containsEntry("value", "1");

        Map<String, Object> q2 = content.get(2);
        assertThat(q2).containsEntry("type", "number").containsEntry("unit", "年").containsEntry("decimals", 0);
        assertThat(strings(q2.get("allow_missing"))).containsExactly("not_applicable");

        Map<String, Object> flow = map(normalized.get("flow"));
        assertThat(strings(flow.get("start"))).containsExactly("fill");
        Map<String, Object> nodes = map(flow.get("nodes"));
        Map<String, Object> fill = map(nodes.get("fill"));
        assertThat(fill).containsEntry("type", "task").containsEntry("view", "fill");
        Map<String, Object> done = map(map(fill.get("actions")).get("done"));
        assertThat(strings(done.get("to"))).containsExactly("end");
        assertThat(map(nodes.get("end"))).containsEntry("type", "end").containsEntry("outcome", "submit");

        Map<String, Object> views = map(normalized.get("views"));
        List<Map<String, Object>> viewBlocks = list(map(views.get("fill")).get("content"));
        assertThat(viewBlocks).extracting(b -> b.get("field"))
                .containsExactly("SCD.Q1", "SCD.PHONE1", "SCD.Q2");

        Map<String, Object> back = adapter.toInternal(normalized, null);
        assertThat(back).containsEntry("scaleCode", "SCD-A").containsEntry("itemCount", 3)
                .containsEntry("category", 1).containsEntry("batch", 1).containsEntry("filler", 3);
        List<Map<String, Object>> backItems = sections(back).stream()
                .flatMap(s -> items(s).stream()).toList();
        assertThat(backItems).hasSize(3);
        Map<String, Object> backPhone = backItems.get(1);
        assertThat(backPhone).containsEntry("type", "text")
                .containsEntry("showIf", "SCDA.SCDQ1 == '1'")
                .containsEntry("required", false);
        assertThat(map(backPhone.get("validation"))).containsEntry("rule", "VR-03");
        assertThat(backItems.get(2)).containsEntry("allowNA", true).containsEntry("unit", "年");
        assertThat(backItems.get(2).get("min")).isEqualTo(0.0);
        assertThat(backItems.get(2).get("max")).isEqualTo(30.0);
    }

    private void assertUnsupported(String normalizedJson) {
        Map<String, Object> map = json(normalizedJson);
        assertThatThrownBy(() -> adapter.toInternal(map, null))
                .isInstanceOfSatisfying(BusinessException.class,
                        e -> assertThat(e.getCode()).isEqualTo(ScaleDefinitionAdapter.ERR_CODE));
    }

    private Map<String, Object> json(String text) {
        try {
            return om.readValue(text, Map.class);
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }

    @SuppressWarnings("unchecked")
    private static Map<String, Object> map(Object value) {
        return (Map<String, Object>) value;
    }

    @SuppressWarnings("unchecked")
    private static List<Map<String, Object>> list(Object value) {
        return (List<Map<String, Object>>) value;
    }

    @SuppressWarnings("unchecked")
    private static List<String> strings(Object value) {
        return (List<String>) value;
    }

    private static List<Map<String, Object>> sections(Map<String, Object> def) {
        return list(def.get("sections"));
    }

    private static List<Map<String, Object>> items(Map<String, Object> section) {
        return list(section.get("items"));
    }

    private static List<Map<String, Object>> options(Map<String, Object> item) {
        return list(item.get("options"));
    }
}
