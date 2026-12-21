package com.adscale.unified;

import com.adscale.common.BusinessException;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.function.Function;

/**
 * 本地量表提交数据 -> 统一结果数据库 v1.0.0 答卷与明细（按同版字典校验，不合法即失败）。
 */
public final class UnifiedResultBuilder {

    public static final String INVALID_CODE = "UNIFIED_RESULT_INVALID";

    private static final ObjectMapper JSON = new ObjectMapper();
    private static final BigDecimal MAX_DURATION = BigDecimal.valueOf(4294967295L);
    private static final Set<String> MISSING_STATES = Set.of(
            "blank", "unknown", "not_tested", "not_checked", "not_obtained",
            "not_applicable", "na", "skipped", "refused", "unable", "no_informant", "informant_refused");

    private static final Map<String, String> DICT_SCALE = Map.ofEntries(
            Map.entry("ADAS", "adas_cog"),
            Map.entry("CDR", "cdr"),
            Map.entry("H1-EDIN", "handedness"),
            Map.entry("H2-MMSE", "mmse"),
            Map.entry("H3-AVLT", "avlt"),
            Map.entry("H4-VFT", "vft"),
            Map.entry("H6-STT", "stt"),
            Map.entry("H7-GDS", "gds15"),
            Map.entry("H8-MES", "mes"),
            Map.entry("SCD-A", "baseline_profile"),
            Map.entry("SCD-D", "scd_q9"),
            Map.entry("SCD-E", "structured_interview"));

    private static final String[] EDIN_FIELDS = {
            "write", "draw", "throw", "scissors", "brush", "knife", "spoon", "comb", "match", "lid"};

    // 本地 AVLT 每轮 12 词顺序：大衣 司机 海棠 士兵 长裤 手套 玉兰 百合 木工 头巾 律师 腊梅
    private static final String[] AVLT_LOCAL_WORDS = {
            "大衣", "司机", "海棠", "士兵", "长裤", "手套", "玉兰", "百合", "木工", "头巾", "律师", "腊梅"};
    // 对应字典选项码：01大衣 02司机 03海棠 04木工 05长裤 06百合 07头巾 08腊梅 09士兵 10玉兰 11律师 12手套
    private static final String[] AVLT_LOCAL_CODES = {
            "01", "02", "03", "09", "05", "12", "10", "06", "04", "07", "11", "08"};

    // 本地 N7 24 词顺序：大衣 司机 海棠 士兵 长裤 手套 玉兰 百合 木工 头巾 律师 腊梅 纽扣 西装 耳环 杜鹃 牡丹 荷花 军人 主任 衬衫 皮鞋 校长 玉米
    private static final String[] AVLT_RECOG_LOCAL = {
            "大衣", "司机", "海棠", "士兵", "长裤", "手套", "玉兰", "百合", "木工", "头巾", "律师", "腊梅",
            "纽扣", "西装", "耳环", "杜鹃", "牡丹", "荷花", "军人", "主任", "衬衫", "皮鞋", "校长", "玉米"};
    // 对应字典 recognition[<code>].answer
    private static final String[] AVLT_RECOG_CODES = {
            "r08", "l10", "r04", "l01", "r01", "r02", "l06", "l03", "r06", "l09", "r10", "r12",
            "l02", "l04", "l05", "r05", "r07", "l08", "r03", "l07", "r09", "l11", "r11", "l12"};
    private static final Set<String> AVLT_TARGETS = Set.of(AVLT_LOCAL_WORDS);

    private static final String[] SCDE_DOMAINS = {"memory", "language", "planning", "attention", "other"};
    private static final String[] SCDE_INFORMANT_DOMAINS = {"memory", "language", "planning", "attention", "other", "behavior"};

    private UnifiedResultBuilder() {
    }

    public static Optional<UnifiedResultPayload> build(String localScaleCode, List<LocalAnswer> answers,
                                                        UnifiedDictionary dictionary) {
        if (localScaleCode == null) {
            return Optional.empty();
        }
        String dictScale = DICT_SCALE.get(localScaleCode);
        if (dictScale == null) {
            return Optional.empty();
        }
        Map<String, UnifiedField> fields = dictionary.fieldsOf(dictScale);
        if (fields == null || fields.isEmpty()) {
            throw new IllegalStateException("统一结果字典缺少量表：" + dictScale);
        }
        Ctx c = new Ctx(dictScale, fields, answers);
        switch (localScaleCode) {
            case "ADAS" -> mapAdas(c);
            case "CDR" -> mapCdr(c);
            case "H1-EDIN" -> mapEdin(c);
            case "H2-MMSE" -> mapMmse(c);
            case "H3-AVLT" -> mapAvlt(c);
            case "H4-VFT" -> mapVft(c);
            case "H6-STT" -> mapStt(c);
            case "H7-GDS" -> mapGds(c);
            case "H8-MES" -> mapMes(c);
            case "SCD-A" -> mapScdA(c);
            case "SCD-D" -> mapScdD(c);
            case "SCD-E" -> mapScdE(c);
            default -> {
                return Optional.empty();
            }
        }
        c.requireCore();
        return Optional.of(new UnifiedResultPayload(dictScale, List.copyOf(c.rows.values())));
    }

    private static void mapAdas(Ctx c) {
        Function<String, String> yn = yesNo("Y", "1", "N", "0");
        for (int r = 1; r <= 3; r++) {
            for (int w = 1; w <= 10; w++) {
                c.mapRadioChoice(String.format("ADAS.Q1.T%02d.W%02d", r, w),
                        String.format("q1_r%d[w%02d].recalled", r, w), yn);
            }
        }
        for (int i = 1; i <= 17; i++) {
            c.mapRadioChoice(String.format("ADAS.Q2.I%02d", i),
                    String.format("q2_objects[n%02d].judgment", i), yn);
        }
        for (int i = 1; i <= 5; i++) {
            c.mapRadioChoice(String.format("ADAS.Q3.S%02d", i), "q3_step" + i, yn);
        }
        for (int i = 1; i <= 5; i++) {
            c.mapRadioChoice(String.format("ADAS.Q5.P%02d", i), "q5_step" + i, yn);
        }
        for (int i = 1; i <= 8; i++) {
            c.mapRadioChoice(String.format("ADAS.Q6.O%02d", i), "q6_part" + i, yn);
        }
        // 我们的第 7 题 Y/N 即受试者回答“答见过/答没见过”，字典码义 1=答见过、0=答没见过
        for (int r = 1; r <= 3; r++) {
            for (int w = 1; w <= 24; w++) {
                c.mapRadioChoice(String.format("ADAS.Q7.T%02d.W%02d", r, w),
                        String.format("q7_r%d[w%02d].seen", r, w), yn);
            }
        }
        for (int q = 8; q <= 12; q++) {
            c.mapRadioNumber("ADAS.Q" + q, "q" + q + "_score", code -> new BigDecimal(code));
        }
    }

    private static void mapCdr(Ctx c) {
        Function<String, String> same = Function.identity();
        Function<String, String> yn12 = yesNo("Y", "1", "N", "2");
        Function<String, String> ny12 = yesNo("N", "1", "Y", "2");
        c.mapRadioChoice("CDR.IM.01", "im_1", ny12);
        c.mapRadioChoice("CDR.IM.02", "im_1a", ny12);
        c.mapRadioChoice("CDR.IM.03", "im_2", same);
        c.mapRadioChoice("CDR.IM.04", "im_3", same);
        c.mapRadioChoice("CDR.IM.05", "im_4", ny12);
        c.mapRadioChoice("CDR.IM.06", "im_5", ny12);
        c.mapRadioChoice("CDR.IM.07", "im_6", same);
        c.mapRadioChoice("CDR.IM.08", "im_7", same);
        c.mapRadioChoice("CDR.IM.09", "im_8", same);
        c.mapTextInput("CDR.IM.10", "im_9_week");
        c.mapTextInput("CDR.IM.11", "im_9_month");
        c.mapDateInput("CDR.IM.12", "im_birth_date", true);
        c.mapTextInput("CDR.IM.13", "im_birth_place");
        c.mapTextInput("CDR.IM.14", "im_school_name");
        c.mapTextInput("CDR.IM.15", "im_school_place");
        c.mapTextInput("CDR.IM.16", "im_school_grade");
        c.mapTextInput("CDR.IM.17", "im_13");
        c.mapTextInput("CDR.IM.18", "im_14");
        c.mapTextInput("CDR.IM.19", "im_15");
        for (int i = 1; i <= 8; i++) {
            c.mapRadioChoice(String.format("CDR.IO.%02d", i), "io_" + i, same);
        }
        c.mapRadioChoice("CDR.IJ.01", "ij_1", same);
        c.mapRadioChoice("CDR.IJ.02", "ij_2", same);
        c.mapRadioChoice("CDR.IJ.03", "ij_3", same);
        // 字典 ij_4 的第 4 个选项码为 9（由于其它原因不如以前好），本地为 4
        c.mapRadioChoice("CDR.IJ.04", "ij_4", code -> "4".equals(code) ? "9" : code);
        c.mapRadioChoice("CDR.IJ.05", "ij_5", same);
        c.mapRadioChoice("CDR.IJ.06", "ij_6", same);
        c.mapRadioChoice("CDR.IS.01", "ic_1", same);
        c.mapRadioChoice("CDR.IS.02", "ic_2", same);
        c.mapRadioChoice("CDR.IS.03", "ic_3", same);
        for (int i = 4; i <= 12; i++) {
            c.mapRadioChoice(String.format("CDR.IS.%02d", i), "ic_" + i, same);
        }
        c.mapRadioChoice("CDR.IS.13", "ic_sufficient", same);
        c.mapTextInput("CDR.IH.01", "ih_1a");
        c.mapTextInput("CDR.IH.02", "ih_1b");
        c.mapTextInput("CDR.IH.03", "ih_2a");
        c.mapTextInput("CDR.IH.04", "ih_2b");
        c.mapTextInput("CDR.IH.05", "ih_3");
        c.mapRadioChoice("CDR.IH.06", "ih_4", same);
        c.mapRadioChoice("CDR.IH.07", "ih_5", same);
        c.mapRadioChoice("CDR.IH.08", "ih_sufficient", same);
        c.mapRadioChoice("CDR.IC.01", "care_dressing", same);
        c.mapRadioChoice("CDR.IC.02", "care_grooming", same);
        c.mapRadioChoice("CDR.IC.03", "care_eating", same);
        c.mapRadioChoice("CDR.IC.04", "care_continence", same);
        c.mapRadioChoice("CDR.SM.01", "pm_1", ny12);
        c.mapTextInput("CDR.SM.02", "pm_2_week");
        c.mapTextInput("CDR.SM.03", "pm_2_month");
        c.mapDateInput("CDR.SM.05", "patient_birth_date", true);
        c.mapTextInput("CDR.SM.06", "patient_birth_place");
        c.mapTextInput("CDR.SM.07", "pm_school_name");
        c.mapTextInput("CDR.SM.08", "pm_school_place");
        c.mapTextInput("CDR.SM.09", "pm_school_grade");
        c.mapTextInput("CDR.SM.10", "pm_7");
        c.mapTextInput("CDR.SM.11", "pm_8");
        c.mapTextInput("CDR.SM.12", "pm_9");
        for (int i = 1; i <= 8; i++) {
            c.mapRadioChoice(String.format("CDR.SO.%02d", i), "po_" + i + "_judgment", yn12);
        }
        c.mapRadioChoice("CDR.SJ.01", "pj_1", same);
        c.mapRadioChoice("CDR.SJ.02", "pj_2", same);
        c.mapRadioChoice("CDR.SJ.03", "pj_3", same);
        c.mapRadioChoice("CDR.SJ.04", "pj_4", same);
        c.mapRadioChoice("CDR.SJ.05", "pj_5", yn12);
        c.mapRadioChoice("CDR.SJ.06", "pj_6", yn12);
        c.mapRadioChoice("CDR.SJ.07", "pj_7", yn12);
        c.mapRadioChoice("CDR.SJ.08", "pj_8", same);
        c.mapRadioChoice("CDR.SJ.09", "pj_9", same);
        c.mapCdrLevel("CDR.MEM", "memory_level");
        c.mapCdrLevel("CDR.ORI", "orientation_level");
        c.mapCdrLevel("CDR.JUD", "judgment_level");
        c.mapCdrLevel("CDR.SOC", "community_level");
        c.mapCdrLevel("CDR.HOM", "home_level");
        c.mapCdrLevel("CDR.PER", "care_level");
        c.mapCdrLevel("CDR.GLOBAL", "global_cdr");
        c.mapNumberInput("CDR.SB", "cdr_sb");
    }

    private static void mapEdin(Ctx c) {
        Function<String, String> hand = code -> switch (code) {
            case "L" -> "2/0";
            case "B" -> "1/1";
            case "R" -> "0/2";
            default -> null;
        };
        for (int i = 0; i < EDIN_FIELDS.length; i++) {
            c.mapRadioChoice(String.format("EDIN.%02d", i + 1), "movements[" + EDIN_FIELDS[i] + "].hand", hand);
        }
    }

    private static void mapMmse(Ctx c) {
        Function<String, BigDecimal> yn = code -> switch (code) {
            case "Y" -> BigDecimal.ONE;
            case "N" -> BigDecimal.ZERO;
            default -> null;
        };
        for (int i = 1; i <= 30; i++) {
            c.mapRadioNumber("MMSE.2." + i, String.format("score_%02d", i), yn);
        }
    }

    private static void mapAvlt(Ctx c) {
        for (int r = 1; r <= 5; r++) {
            String prefix = "AVLT.N" + r + ".W";
            boolean complete = true;
            List<String> hits = new ArrayList<>();
            int correct = 0;
            for (int w = 1; w <= 12; w++) {
                LocalAnswer a = c.answer(prefix + String.format("%02d", w));
                if (a == null || a.isNa()) {
                    complete = false;
                    break;
                }
                String code = a.optionCode();
                if ("Y".equals(code)) {
                    hits.add(AVLT_LOCAL_CODES[w - 1]);
                    correct++;
                } else if (!"N".equals(code)) {
                    throw invalid(prefix + w + " 选项非法：" + code);
                }
            }
            if (!complete) {
                continue;
            }
            String hitsField = r <= 3 ? "learning[n" + r + "].hits" : "delayed[n" + r + "].hits";
            c.choices(c.field(hitsField), hits);
            c.number(c.field("n" + r + "_correct"), BigDecimal.valueOf(correct));
        }
        LocalAnswer c1 = c.answer("AVLT.N6.C01");
        LocalAnswer c2 = c.answer("AVLT.N6.C02");
        LocalAnswer c3 = c.answer("AVLT.N6.C03");
        if (present(c1) && present(c2) && present(c3)) {
            BigDecimal sum = c.numberValue("AVLT.N6.C01", c1)
                    .add(c.numberValue("AVLT.N6.C02", c2))
                    .add(c.numberValue("AVLT.N6.C03", c3));
            c.number(c.field("n6_correct"), sum);
        }
        boolean n7Complete = true;
        int left = 0;
        int right = 0;
        for (int i = 0; i < 24; i++) {
            String itemCode = String.format("AVLT.N7.W%02d", i + 1);
            String fieldCode = "recognition[" + AVLT_RECOG_CODES[i] + "].answer";
            LocalAnswer a = c.answer(itemCode);
            if (a == null) {
                n7Complete = false;
                continue;
            }
            if (a.isNa()) {
                c.missing(c.field(fieldCode), "na");
                n7Complete = false;
                continue;
            }
            String code = a.optionCode();
            boolean target = AVLT_TARGETS.contains(AVLT_RECOG_LOCAL[i]);
            boolean correct;
            if ("OLD".equals(code)) {
                c.choice(c.field(fieldCode), "1");
                correct = target;
            } else if ("NEW".equals(code)) {
                c.choice(c.field(fieldCode), "0");
                correct = !target;
            } else {
                throw invalid(itemCode + " 选项非法：" + code);
            }
            if (correct) {
                if (AVLT_RECOG_CODES[i].startsWith("l")) {
                    left++;
                } else {
                    right++;
                }
            }
        }
        if (n7Complete) {
            c.number(c.field("n7_left"), BigDecimal.valueOf(left));
            c.number(c.field("n7_right"), BigDecimal.valueOf(right));
        }
    }

    private static void mapVft(Ctx c) {
        c.mapNumberInput("VFT.T60", "correct_count");
    }

    private static void mapStt(Ctx c) {
        c.mapDurationInput("STT.A.P1.SEC", "a_practice_elapsed");
        c.mapDurationInput("STT.A.T1.SEC", "a_test_elapsed");
        c.mapDurationInput("STT.B.P1.SEC", "b_practice_elapsed");
        c.mapDurationInput("STT.B.T1.SEC", "b_test_elapsed");
    }

    private static void mapGds(Ctx c) {
        Function<String, String> yn = yesNo("Y", "1", "N", "0");
        for (int i = 1; i <= 15; i++) {
            c.mapRadioChoice(String.format("GDS.%02d", i), "q" + i, yn);
        }
    }

    private static void mapMes(Ctx c) {
        c.mapNumberInput("MES.N1", "n1_score");
        c.mapNumberInput("MES.N2", "n2_score");
        c.mapNumberInput("MES.N3", "n3_score");
        c.mapNumberInput("MES.FLU", "kitchen_score");
        c.mapNumberInput("MES.TAP1", "conflict_score");
        c.mapNumberInput("MES.REC4", "short_score");
        c.mapNumberInput("MES.TAP2", "stop_score");
        c.mapNumberInput("MES.REC5", "long_score");
        LocalAnswer right = c.answer("MES.HAND.R");
        LocalAnswer left = c.answer("MES.HAND.L");
        if (present(right) && present(left)) {
            BigDecimal sum = c.numberValue("MES.HAND.R", right).add(c.numberValue("MES.HAND.L", left));
            c.number(c.field("gestures_score"), sum);
        }
    }

    private static void mapScdA(Ctx c) {
        Function<String, String> same = Function.identity();
        c.mapRadioChoice("SCD.A1", "a1", same);
        c.mapNumberInput("SCD.A2", "a2");
        c.mapDateInput("SCD.A3", "a3", false);
        c.mapNumberInput("SCD.A4", "a4");
        c.mapNumberInput("SCD.A5", "a5");
        c.mapNumberInput("SCD.A6", "a6");
        c.mapRadioChoice("SCD.A7", "a7", same);
        c.mapRadioChoice("SCD.A7.1", "a7_1", same);
        c.mapRadioChoice("SCD.A8", "a8", same);
        c.mapRadioChoice("SCD.A9.1", "a9_1", same);
        c.mapCheckbox("SCD.A9.2", "a9_2", code -> "9".equals(code) ? "6" : code);
        c.mapRadioChoice("SCD.A9.3", "a9_3", same);
        c.mapRadioChoice("SCD.A9.4", "a9_4", same);
        c.mapRadioChoice("SCD.A9.5", "a9_5", same);
        c.mapRadioChoice("SCD.A10", "a10", same);
    }

    private static void mapScdD(Ctx c) {
        Function<String, String> yn12 = yesNo("Y", "1", "N", "2");
        Function<String, String> freq = code -> switch (code) {
            case "3" -> "1";
            case "2" -> "2";
            case "1" -> "3";
            default -> null;
        };
        c.mapRadioChoice("SCD.D01", "q1", yn12);
        c.mapRadioChoice("SCD.D02", "q2", yn12);
        c.mapRadioChoice("SCD.D03", "q3", yn12);
        c.mapRadioChoice("SCD.D04", "q4", freq);
        c.mapRadioChoice("SCD.D05", "q5", freq);
        c.mapRadioChoice("SCD.D06", "q6", yn12);
        c.mapRadioChoice("SCD.D07", "q7", freq);
        c.mapRadioChoice("SCD.D08", "q8", yn12);
        c.mapRadioChoice("SCD.D09", "q9", yn12);
    }

    private static void mapScdE(Ctx c) {
        Function<String, String> yn10 = yesNo("Y", "1", "N", "0");
        Function<String, String> same = Function.identity();
        Function<String, String> relation = code -> switch (code) {
            case "1" -> "spouse";
            case "2" -> "child";
            case "3" -> "sibling";
            case "4" -> "friend";
            case "5" -> "other";
            default -> null;
        };
        for (int i = 0; i < SCDE_DOMAINS.length; i++) {
            c.mapRadioChoice("SCD.E" + (i + 1), "initial_" + SCDE_DOMAINS[i], yn10);
            String item = "SCD.EI." + (i + 1);
            String prefix = "patient_" + SCDE_DOMAINS[i];
            c.mapRadioChoice(item, prefix + ".decline", yn10);
            c.mapRadioChoice(item + ".A", prefix + ".worry", same);
            c.mapRadioChoice(item + ".B", prefix + ".onset", same);
            c.mapRadioChoice(item + ".C", prefix + ".peers", same);
            c.mapRadioChoice(item + ".D", prefix + ".consulted", same);
            c.mapNumberInput(item + ".E", prefix + ".months");
        }
        c.mapTextInput("SCD.EI.5.T", "patient_other.description");
        LocalAnswer informant0 = c.answer("SCD.IN.0");
        if (informant0 != null) {
            if (informant0.isNa()) {
                throw invalid("SCD.IN.0 不支持 NA");
            }
            String code = informant0.optionCode();
            if ("2".equals(code)) {
                c.choice(c.field("informant_status"), "no_informant");
            } else if ("3".equals(code)) {
                c.choice(c.field("informant_status"), "informant_refused");
            } else if (!"1".equals(code)) {
                throw invalid("SCD.IN.0 选项非法：" + code);
            }
        }
        c.mapRadioChoice("SCD.IN.1", "informant_relation", relation);
        for (int i = 0; i < SCDE_INFORMANT_DOMAINS.length; i++) {
            String item = "SCD.IN.Q" + (i + 1);
            String prefix = "informant_" + SCDE_INFORMANT_DOMAINS[i];
            c.mapRadioChoice(item, prefix + ".decline", yn10);
            c.mapRadioChoice(item + ".A", prefix + ".onset", same);
        }
        c.mapRadioChoice("SCD.AD.1", "additional_cause", yn10);
        c.mapRadioChoice("SCD.AD.2", "additional_fluctuation", yn10);
        c.mapRadioChoice("SCD.AD.3", "additional_onset", code -> switch (code) {
            case "1" -> "sudden";
            case "2" -> "unknown";
            case "3" -> "chronic";
            default -> null;
        });
        c.mapRadioChoice("SCD.AD.4", "additional_progress", code -> switch (code) {
            case "1" -> "rapid";
            case "2" -> "unknown";
            case "3" -> "slow";
            case "4" -> "stepwise";
            default -> null;
        });
    }

    private static Function<String, String> yesNo(String yesLocal, String yesDict, String noLocal, String noDict) {
        return code -> {
            if (yesLocal.equals(code)) {
                return yesDict;
            }
            if (noLocal.equals(code)) {
                return noDict;
            }
            return null;
        };
    }

    private static boolean present(LocalAnswer a) {
        return a != null && !a.isNa();
    }

    private static BusinessException invalid(String message) {
        return BusinessException.badRequest(INVALID_CODE, message);
    }

    private static String jsonString(String value) {
        try {
            return JSON.writeValueAsString(value);
        } catch (JsonProcessingException e) {
            throw new IllegalStateException(e);
        }
    }

    private static String jsonStrings(List<String> values) {
        try {
            return JSON.writeValueAsString(values);
        } catch (JsonProcessingException e) {
            throw new IllegalStateException(e);
        }
    }

    private static final class Ctx {

        private final String scaleCode;
        private final Map<String, UnifiedField> fields;
        private final Map<String, LocalAnswer> byItem = new HashMap<>();
        private final Map<String, UnifiedResultRow> rows = new LinkedHashMap<>();

        private Ctx(String scaleCode, Map<String, UnifiedField> fields, List<LocalAnswer> answers) {
            this.scaleCode = scaleCode;
            this.fields = fields;
            for (LocalAnswer answer : answers) {
                byItem.put(answer.itemCode(), answer);
            }
        }

        LocalAnswer answer(String itemCode) {
            return byItem.get(itemCode);
        }

        UnifiedField field(String fieldCode) {
            UnifiedField field = fields.get(fieldCode);
            if (field == null) {
                throw new IllegalStateException("映射字段不在统一结果字典中：" + scaleCode + "." + fieldCode);
            }
            return field;
        }

        void addRow(UnifiedField field, String answerState, String valueJson, String optionCode) {
            if (rows.containsKey(field.fieldCode())) {
                throw invalid(field.fieldCode() + " 重复写入");
            }
            rows.put(field.fieldCode(), new UnifiedResultRow(
                    field.fieldCode(), "default", field.purpose(), field.valueType(),
                    valueJson, answerState, optionCode));
        }

        void choice(UnifiedField field, String optionCode) {
            if (!"choice".equals(field.valueType())) {
                throw new IllegalStateException("映射值类型不符：" + field.fieldCode());
            }
            UnifiedOption option = field.option(optionCode);
            if (option == null) {
                throw invalid(field.fieldCode() + " 选项不在字典中：" + optionCode);
            }
            if (option.missingState() != null) {
                addRow(field, option.missingState(), null, optionCode);
            } else {
                addRow(field, "answered", jsonString(optionCode), null);
            }
        }

        void number(UnifiedField field, BigDecimal raw) {
            if (!"number".equals(field.valueType())) {
                throw new IllegalStateException("映射值类型不符：" + field.fieldCode());
            }
            BigDecimal value = raw.stripTrailingZeros();
            if (value.scale() < 0) {
                value = value.setScale(0);
            }
            if (field.minimum() != null && value.compareTo(field.minimum()) < 0) {
                throw invalid(field.fieldCode() + " 数值低于下限：" + value.toPlainString());
            }
            if (field.maximum() != null && value.compareTo(field.maximum()) > 0) {
                throw invalid(field.fieldCode() + " 数值高于上限：" + value.toPlainString());
            }
            if (field.decimals() != null && value.scale() > field.decimals()) {
                throw invalid(field.fieldCode() + " 小数位数超出上限：" + value.toPlainString());
            }
            addRow(field, "answered", value.toPlainString(), null);
        }

        void duration(UnifiedField field, BigDecimal raw) {
            if (!"duration".equals(field.valueType())) {
                throw new IllegalStateException("映射值类型不符：" + field.fieldCode());
            }
            BigDecimal value = raw.stripTrailingZeros();
            if (value.scale() > 0) {
                throw invalid(field.fieldCode() + " 时长必须为非负整数秒");
            }
            if (value.signum() < 0 || value.compareTo(MAX_DURATION) > 0) {
                throw invalid(field.fieldCode() + " 时长超出范围");
            }
            addRow(field, "answered", value.toBigIntegerExact().toString(), null);
        }

        void text(UnifiedField field, String text) {
            if (!"text".equals(field.valueType())) {
                throw new IllegalStateException("映射值类型不符：" + field.fieldCode());
            }
            if (text == null || text.trim().isEmpty()) {
                throw invalid(field.fieldCode() + " 文本为空");
            }
            addRow(field, "answered", jsonString(text), null);
        }

        void date(UnifiedField field, String raw) {
            if (!"date".equals(field.valueType())) {
                throw new IllegalStateException("映射值类型不符：" + field.fieldCode());
            }
            LocalDate date;
            try {
                date = LocalDate.parse(raw);
            } catch (RuntimeException e) {
                throw invalid(field.fieldCode() + " 日期格式非法：" + raw);
            }
            if (date.getYear() < 1000 || date.getYear() > 9999) {
                throw invalid(field.fieldCode() + " 日期超出范围：" + raw);
            }
            addRow(field, "answered", jsonString(date.toString()), null);
        }

        void choices(UnifiedField field, List<String> codes) {
            if (!"choices".equals(field.valueType())) {
                throw new IllegalStateException("映射值类型不符：" + field.fieldCode());
            }
            Set<String> seen = new HashSet<>();
            for (String code : codes) {
                UnifiedOption option = field.option(code);
                if (option == null) {
                    throw invalid(field.fieldCode() + " 选项不在字典中：" + code);
                }
                if (option.missingState() != null) {
                    throw invalid(field.fieldCode() + " 缺失选项不能作为多选值：" + code);
                }
                if (!seen.add(code)) {
                    throw invalid(field.fieldCode() + " 选项重复：" + code);
                }
            }
            if (codes.isEmpty() && !field.allowEmpty()) {
                throw invalid(field.fieldCode() + " 不允许空数组");
            }
            if (codes.size() > 1 && codes.stream().anyMatch(field::isExclusive)) {
                throw invalid(field.fieldCode() + " 互斥选项不能与其他选项同时选择");
            }
            List<String> sorted = new ArrayList<>(codes);
            sorted.sort(Comparator.comparingInt(field::optionIndex));
            addRow(field, "answered", jsonStrings(sorted), null);
        }

        void missing(UnifiedField field, String answerState) {
            if (!MISSING_STATES.contains(answerState)) {
                throw new IllegalStateException("非法缺失状态：" + answerState);
            }
            addRow(field, answerState, null, null);
        }

        void requireCore() {
            boolean hasCore = rows.values().stream().anyMatch(r -> field(r.fieldCode()).core());
            if (!hasCore) {
                throw invalid(scaleCode + " 缺少 core 字段");
            }
        }

        void mapRadioChoice(String itemCode, String fieldCode, Function<String, String> mapper) {
            LocalAnswer answer = answer(itemCode);
            if (answer == null) {
                return;
            }
            UnifiedField field = field(fieldCode);
            if (answer.isNa()) {
                missing(field, "na");
                return;
            }
            String localCode = answer.optionCode();
            if (localCode == null) {
                throw invalid(itemCode + " 缺少选项值");
            }
            String mapped = mapper.apply(localCode);
            if (mapped == null) {
                throw invalid(itemCode + " 选项无法映射：" + localCode);
            }
            choice(field, mapped);
        }

        void mapRadioNumber(String itemCode, String fieldCode, Function<String, BigDecimal> mapper) {
            LocalAnswer answer = answer(itemCode);
            if (answer == null) {
                return;
            }
            UnifiedField field = field(fieldCode);
            if (answer.isNa()) {
                missing(field, "na");
                return;
            }
            String localCode = answer.optionCode();
            if (localCode == null) {
                throw invalid(itemCode + " 缺少选项值");
            }
            BigDecimal mapped = mapper.apply(localCode);
            if (mapped == null) {
                throw invalid(itemCode + " 选项无法映射：" + localCode);
            }
            number(field, mapped);
        }

        void mapCdrLevel(String itemCode, String fieldCode) {
            LocalAnswer answer = answer(itemCode);
            if (answer == null) {
                return;
            }
            UnifiedField field = field(fieldCode);
            if (answer.isNa()) {
                missing(field, "na");
                return;
            }
            String code = answer.optionCode();
            if ("9".equals(code)) {
                missing(field, "unknown");
                return;
            }
            if (code == null) {
                throw invalid(itemCode + " 缺少选项值");
            }
            try {
                number(field, new BigDecimal(code));
            } catch (NumberFormatException e) {
                throw invalid(itemCode + " 选项无法映射：" + code);
            }
        }

        void mapNumberInput(String itemCode, String fieldCode) {
            LocalAnswer answer = answer(itemCode);
            if (answer == null) {
                return;
            }
            UnifiedField field = field(fieldCode);
            if (answer.isNa()) {
                missing(field, "na");
                return;
            }
            number(field, numberValue(itemCode, answer));
        }

        void mapDurationInput(String itemCode, String fieldCode) {
            LocalAnswer answer = answer(itemCode);
            if (answer == null) {
                return;
            }
            UnifiedField field = field(fieldCode);
            if (answer.isNa()) {
                missing(field, "na");
                return;
            }
            duration(field, numberValue(itemCode, answer));
        }

        BigDecimal numberValue(String itemCode, LocalAnswer answer) {
            JsonNode value = answer.value();
            if (value == null || !value.isNumber()) {
                throw invalid(itemCode + " 必须为数字");
            }
            return value.decimalValue();
        }

        void mapTextInput(String itemCode, String fieldCode) {
            LocalAnswer answer = answer(itemCode);
            if (answer == null) {
                return;
            }
            UnifiedField field = field(fieldCode);
            if (answer.isNa()) {
                missing(field, "na");
                return;
            }
            JsonNode value = answer.value();
            if (value == null || !value.isTextual()) {
                throw invalid(itemCode + " 必须为文本");
            }
            text(field, value.asText());
        }

        void mapDateInput(String itemCode, String fieldCode, boolean asText) {
            LocalAnswer answer = answer(itemCode);
            if (answer == null) {
                return;
            }
            UnifiedField field = field(fieldCode);
            if (answer.isNa()) {
                missing(field, "na");
                return;
            }
            JsonNode value = answer.value();
            if (value == null || !value.isTextual()) {
                throw invalid(itemCode + " 必须为日期文本");
            }
            if (asText) {
                text(field, value.asText());
            } else {
                date(field, value.asText());
            }
        }

        void mapCheckbox(String itemCode, String fieldCode, Function<String, String> mapper) {
            LocalAnswer answer = answer(itemCode);
            if (answer == null) {
                return;
            }
            UnifiedField field = field(fieldCode);
            if (answer.isNa()) {
                missing(field, "na");
                return;
            }
            JsonNode value = answer.value();
            if (value == null || !value.isArray()) {
                throw invalid(itemCode + " 必须为选项数组");
            }
            List<String> mapped = new ArrayList<>();
            for (JsonNode element : value) {
                if (!element.isTextual()) {
                    throw invalid(itemCode + " 选项必须为字符串");
                }
                String code = mapper.apply(element.asText());
                if (code == null) {
                    throw invalid(itemCode + " 选项无法映射：" + element.asText());
                }
                mapped.add(code);
            }
            choices(field, mapped);
        }
    }
}
