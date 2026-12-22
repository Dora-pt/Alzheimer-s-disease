package com.adscale.unified;

import com.adscale.common.BusinessException;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.format.DateTimeFormatter;
import java.time.format.ResolverStyle;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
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
            Map.entry("H5-BNT", "bnt"),
            Map.entry("H6-STT", "stt"),
            Map.entry("H7-GDS", "gds15"),
            Map.entry("H8-MES", "mes"),
            Map.entry("SCD-A", "baseline_profile"),
            Map.entry("SCD-D", "scd_q9"),
            Map.entry("SCD-E", "structured_interview"),
            Map.entry("F9-HAMD", "hamd17"),
            Map.entry("F10-HAMA", "hama14"),
            Map.entry("H9-FAQ", "faq"),
            Map.entry("H10-NPI", "npi"),
            Map.entry("H11-ECOG", "ecog"),
            Map.entry("H12-PSQI", "psqi"),
            Map.entry("H13-RBDSQ", "rbdsq"),
            Map.entry("H14-ESS", "ess"),
            Map.entry("H15-MOCA", "mocab"),
            Map.entry("H16-SCEN", "scenario"),
            Map.entry("LMEM", "logical_memory"),
            Map.entry("SCD-F", "present_illness"),
            Map.entry("SCD-G", "exam_diagnosis"));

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

    // ADAS Q7 每试次 24 词中的目标词位置（从 1 起），其余为干扰词
    private static final int[][] ADAS_TARGETS = {
            {1, 3, 6, 7, 8, 12, 13, 16, 17, 20, 21, 23},
            {2, 5, 6, 7, 8, 10, 13, 15, 16, 17, 18, 23},
            {2, 5, 7, 9, 11, 12, 13, 15, 18, 20, 21, 22}};

    // GDS-15 反向计分条目
    private static final Set<Integer> GDS_REVERSE = Set.of(1, 5, 7, 11, 13);

    // 本地 H5-BNT 图卡序号，顺序对应字典 cards[item_01..30]
    private static final String[] BNT_LOCAL_CARDS = {
            "02", "03", "06", "08", "09", "12", "14", "15", "16", "17",
            "21", "22", "24", "25", "30", "31", "33", "36", "37", "38",
            "42", "43", "46", "47", "50", "52", "54", "57", "59", "60"};
    // 本地三选一选项码 A/B/C 与字典 cards[item_N].recognition 选项码 1/2/3 一一对应
    private static final String BNT_CHOICE_CODES = "ABC";

    private static final DateTimeFormatter TIME_FORMAT =
            DateTimeFormatter.ofPattern("HH:mm").withResolverStyle(ResolverStyle.STRICT);

    // 本地 LMEM 故事单元 / 主题单元顺序对应字典选项码
    private static final String[] LMEM_STORY_CODES = {
            "six", "monday", "evening", "wang", "jianguo", "shenzhen", "tv_start", "put_on_coat",
            "go_out", "forecast", "changed_plan", "storm_warning", "surroundings", "next_hours",
            "until_morning", "forecaster", "hail", "one_meter", "rain", "drop", "fifteen",
            "stay_home", "take_off_coat", "sit_down", "tv_end"};
    private static final String[] LMEM_THEME_CODES = {
            "man", "ready_to_leave", "forecast", "storm_area", "storm_duration", "storm_details",
            "stay_inside", "tv_end"};

    // 本地 MoCA-B 条目标号顺序对应字典选项码
    private static final String[] MOCA_ORIENTATION_CODES = {"time", "weekday", "month", "year", "place", "city"};
    private static final String[] MOCA_ABSTRACTION_CODES = {"transport", "instruments", "direction"};
    private static final String[] MOCA_RECALL_CODES = {"1", "2", "3", "4", "5"};
    private static final String[] MOCA_NAMING_CODES = {"zebra", "peacock", "tiger", "butterfly"};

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
            case "H5-BNT" -> mapBnt(c);
            case "H6-STT" -> mapStt(c);
            case "H7-GDS" -> mapGds(c);
            case "H8-MES" -> mapMes(c);
            case "SCD-A" -> mapScdA(c);
            case "SCD-D" -> mapScdD(c);
            case "SCD-E" -> mapScdE(c);
            case "F9-HAMD" -> mapHamd(c);
            case "F10-HAMA" -> mapHama(c);
            case "H9-FAQ" -> mapFaq(c);
            case "H10-NPI" -> mapNpi(c);
            case "H11-ECOG" -> mapEcog(c);
            case "H12-PSQI" -> mapPsqi(c);
            case "H13-RBDSQ" -> mapRbdsq(c);
            case "H14-ESS" -> mapEss(c);
            case "H15-MOCA" -> mapMoca(c);
            case "H16-SCEN" -> mapScen(c);
            case "LMEM" -> mapLmem(c);
            case "SCD-F" -> mapScdF(c);
            case "SCD-G" -> mapScdG(c);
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
        mapAdasDerived(c);
    }

    private static void mapAdasDerived(Ctx c) {
        // 单词回忆：每试次未能回忆词数，以及三试次平均分
        int[] missed = new int[3];
        boolean missedAll = true;
        for (int r = 1; r <= 3; r++) {
            Integer count = countOption(c, "ADAS.Q1.T" + String.format("%02d", r) + ".W%02d", 10, "N");
            if (count == null) {
                missedAll = false;
                continue;
            }
            missed[r - 1] = count;
            c.number(c.field("q1_r" + r + "_missed"), BigDecimal.valueOf(count));
        }
        if (missedAll) {
            c.number(c.field("q1_score"), average(missed[0], missed[1], missed[2]));
        }
        // 单词辨认：每试次答“否”的目标词数，以及三试次平均分
        int[] targetErrors = new int[3];
        boolean recognitionAll = true;
        for (int r = 1; r <= 3; r++) {
            boolean complete = true;
            int errors = 0;
            for (int w = 1; w <= 24; w++) {
                String itemCode = String.format("ADAS.Q7.T%02d.W%02d", r, w);
                LocalAnswer a = c.answer(itemCode);
                if (!present(a)) {
                    complete = false;
                    continue;
                }
                if (contains(ADAS_TARGETS[r - 1], w) && "N".equals(a.optionCode())) {
                    errors++;
                }
            }
            if (!complete) {
                recognitionAll = false;
                continue;
            }
            targetErrors[r - 1] = errors;
            c.number(c.field("q7_r" + r + "_target_errors"), BigDecimal.valueOf(errors));
        }
        if (recognitionAll) {
            c.number(c.field("q7_score"), average(targetErrors[0], targetErrors[1], targetErrors[2]));
        }
        // 命名、指令、意向性练习、定向：按错误数查字典分级
        Integer q2Errors = countOption(c, "ADAS.Q2.I%02d", 17, "N");
        if (q2Errors != null) {
            int score = q2Errors <= 2 ? 0
                    : q2Errors <= 5 ? 1
                    : q2Errors <= 8 ? 2
                    : q2Errors <= 11 ? 3
                    : q2Errors <= 14 ? 4 : 5;
            c.number(c.field("q2_score"), BigDecimal.valueOf(score));
        }
        Integer q3Errors = countOption(c, "ADAS.Q3.S%02d", 5, "N");
        if (q3Errors != null) {
            c.number(c.field("q3_score"), BigDecimal.valueOf(q3Errors));
        }
        Integer q5Errors = countOption(c, "ADAS.Q5.P%02d", 5, "N");
        if (q5Errors != null) {
            c.number(c.field("q5_score"), BigDecimal.valueOf(q5Errors));
        }
        Integer q6Errors = countOption(c, "ADAS.Q6.O%02d", 8, "N");
        if (q6Errors != null) {
            c.number(c.field("q6_score"), BigDecimal.valueOf(q6Errors));
        }
        // q4_score 为评定分且与本地按幅判定口径不一致，total_score 依赖 q4_score，均不生成
    }

    /** 统计一组条目中指定选项码的个数；任一条目未作答或为 NA 时返回 null。 */
    private static Integer countOption(Ctx c, String format, int count, String optionCode) {
        int hits = 0;
        for (int i = 1; i <= count; i++) {
            LocalAnswer a = c.answer(String.format(format, i));
            if (!present(a)) {
                return null;
            }
            if (optionCode.equals(a.optionCode())) {
                hits++;
            }
        }
        return hits;
    }

    private static BigDecimal average(int a, int b, int d) {
        return BigDecimal.valueOf(a + b + d).divide(BigDecimal.valueOf(3), 2, RoundingMode.HALF_UP);
    }

    private static boolean contains(int[] values, int value) {
        for (int v : values) {
            if (v == value) {
                return true;
            }
        }
        return false;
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
        int sum = 0;
        boolean complete = true;
        for (int i = 0; i < EDIN_FIELDS.length; i++) {
            String itemCode = String.format("EDIN.%02d", i + 1);
            c.mapRadioChoice(itemCode, "movements[" + EDIN_FIELDS[i] + "].hand", hand);
            LocalAnswer a = c.answer(itemCode);
            if (!present(a)) {
                complete = false;
                continue;
            }
            sum += switch (a.optionCode()) {
                case "L" -> -1;
                case "B" -> 0;
                case "R" -> 1;
                default -> throw invalid(itemCode + " 选项非法：" + a.optionCode());
            };
        }
        if (complete) {
            c.number(c.field("laterality_index"), BigDecimal.valueOf(sum * 5L));
        }
    }

    private static void mapMmse(Ctx c) {
        Function<String, BigDecimal> yn = code -> switch (code) {
            case "Y" -> BigDecimal.ONE;
            case "N" -> BigDecimal.ZERO;
            default -> null;
        };
        int total = 0;
        boolean complete = true;
        for (int i = 1; i <= 30; i++) {
            String itemCode = "MMSE.2." + i;
            c.mapRadioNumber(itemCode, String.format("score_%02d", i), yn);
            LocalAnswer a = c.answer(itemCode);
            if (!present(a)) {
                complete = false;
                continue;
            }
            if ("Y".equals(a.optionCode())) {
                total++;
            }
        }
        if (complete) {
            c.number(c.field("total"), BigDecimal.valueOf(total));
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

    private static void mapBnt(Ctx c) {
        int total = 0;
        boolean totalComputable = true;
        for (int i = 0; i < BNT_LOCAL_CARDS.length; i++) {
            String card = BNT_LOCAL_CARDS[i];
            String dictItem = String.format("item_%02d", i + 1);
            String namItem = "BNT." + card + ".NAM";
            String cueItem = "BNT." + card + ".CUE";
            String choItem = "BNT." + card + ".CHO";
            LocalAnswer nam = c.answer(namItem);
            LocalAnswer cue = c.answer(cueItem);
            LocalAnswer cho = c.answer(choItem);
            validateYesNo(namItem, nam);
            validateYesNo(cueItem, cue);
            // 三选一辨认存储患者实际选择的选项（A/B/C → 1/2/3），不判对错
            if (cho != null) {
                UnifiedField field = c.field("cards[" + dictItem + "].recognition");
                if (cho.isNa()) {
                    c.missing(field, "na");
                } else {
                    String code = cho.optionCode();
                    int pos = code == null ? -1 : BNT_CHOICE_CODES.indexOf(code);
                    if (pos < 0) {
                        throw invalid(choItem + " 选项非法：" + code);
                    }
                    c.choice(field, String.valueOf(pos + 1));
                }
            }
            // 首次回答 / 提示后回答为自由文本，本系统只记录对错不采集原话，无法映射；明确 NA 时写缺失
            if (nam != null && nam.isNa()) {
                c.missing(c.field("cards[" + dictItem + "].spontaneous"), "na");
            }
            if (cue != null && cue.isNa()) {
                c.missing(c.field("cards[" + dictItem + "].semantic_reply"), "na");
            }
            String namCode = present(nam) ? nam.optionCode() : null;
            String cueCode = present(cue) ? cue.optionCode() : null;
            boolean scored = false;
            if ("Y".equals(namCode)) {
                total++;
                scored = true;
            } else if ("N".equals(namCode) && cueCode != null) {
                if ("Y".equals(cueCode)) {
                    total++;
                }
                scored = true;
            }
            if (!scored) {
                totalComputable = false;
            }
        }
        if (!totalComputable) {
            throw invalid("H5-BNT 无法计算命名总分：30 张图卡均需完成自发/提示后命名判定");
        }
        c.number(c.field("total"), BigDecimal.valueOf(total));
    }

    private static void validateYesNo(String itemCode, LocalAnswer answer) {
        if (answer == null || answer.isNa()) {
            return;
        }
        String code = answer.optionCode();
        if (!"Y".equals(code) && !"N".equals(code)) {
            throw invalid(itemCode + " 选项非法：" + code);
        }
    }

    private static void mapStt(Ctx c) {
        c.mapDurationInput("STT.A.P1.SEC", "a_practice_elapsed");
        c.mapDurationInput("STT.A.T1.SEC", "a_test_elapsed");
        c.mapDurationInput("STT.B.P1.SEC", "b_practice_elapsed");
        c.mapDurationInput("STT.B.T1.SEC", "b_test_elapsed");
    }

    private static void mapGds(Ctx c) {
        Function<String, String> yn = yesNo("Y", "1", "N", "0");
        int total = 0;
        boolean complete = true;
        for (int i = 1; i <= 15; i++) {
            String itemCode = String.format("GDS.%02d", i);
            c.mapRadioChoice(itemCode, "q" + i, yn);
            LocalAnswer a = c.answer(itemCode);
            if (!present(a)) {
                complete = false;
                continue;
            }
            int raw = "Y".equals(a.optionCode()) ? 1 : 0;
            int score = GDS_REVERSE.contains(i) ? 1 - raw : raw;
            c.number(c.field("q" + i + "_score"), BigDecimal.valueOf(score));
            total += score;
        }
        if (complete) {
            c.number(c.field("total"), BigDecimal.valueOf(total));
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
        // 总分 = 第 1 题(N1+N2+N3) + 第 2–4 题 + 第 5 题(左右手) + 第 6–7 题，全部录入时才生成
        String[] totalItems = {
                "MES.N1", "MES.N2", "MES.N3", "MES.FLU", "MES.TAP1", "MES.REC4",
                "MES.HAND.R", "MES.HAND.L", "MES.TAP2", "MES.REC5"};
        BigDecimal total = BigDecimal.ZERO;
        boolean complete = true;
        for (String item : totalItems) {
            LocalAnswer a = c.answer(item);
            if (!present(a)) {
                complete = false;
                continue;
            }
            total = total.add(c.numberValue(item, a));
        }
        if (complete) {
            c.number(c.field("total_score"), total);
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
        // 总分：是/经常=1，偶尔=0.5，否/从未=0，9 题全部作答时生成
        BigDecimal total = BigDecimal.ZERO;
        boolean complete = true;
        for (int i = 1; i <= 9; i++) {
            LocalAnswer a = c.answer(String.format("SCD.D%02d", i));
            if (!present(a)) {
                complete = false;
                continue;
            }
            boolean frequency = i == 4 || i == 5 || i == 7;
            String code = a.optionCode();
            BigDecimal points;
            if (frequency) {
                points = switch (code) {
                    case "3" -> BigDecimal.ONE;
                    case "2" -> new BigDecimal("0.5");
                    case "1" -> BigDecimal.ZERO;
                    default -> throw invalid("SCD.D" + String.format("%02d", i) + " 选项非法：" + code);
                };
            } else {
                points = switch (code) {
                    case "Y" -> BigDecimal.ONE;
                    case "N" -> BigDecimal.ZERO;
                    default -> throw invalid("SCD.D" + String.format("%02d", i) + " 选项非法：" + code);
                };
            }
            total = total.add(points);
        }
        if (complete) {
            c.number(c.field("total"), total);
        }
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

    private static void mapHamd(Ctx c) {
        int total = 0;
        boolean complete = true;
        for (int i = 1; i <= 17; i++) {
            String itemCode = String.format("HAMD.%02d", i);
            c.mapRadioNumber(itemCode, String.format("score_%02d", i), UnifiedResultBuilder::numericCode);
            LocalAnswer a = c.answer(itemCode);
            if (!present(a)) {
                complete = false;
                continue;
            }
            total += numericCode(a.optionCode()).intValueExact();
        }
        if (complete) {
            c.number(c.field("total"), BigDecimal.valueOf(total));
        }
    }

    private static void mapHama(Ctx c) {
        int total = 0;
        boolean complete = true;
        for (int i = 1; i <= 14; i++) {
            String itemCode = String.format("HAMA.%02d", i);
            c.mapRadioNumber(itemCode, String.format("score_%02d", i), UnifiedResultBuilder::numericCode);
            LocalAnswer a = c.answer(itemCode);
            if (!present(a)) {
                complete = false;
                continue;
            }
            total += numericCode(a.optionCode()).intValueExact();
        }
        if (complete) {
            c.number(c.field("total"), BigDecimal.valueOf(total));
        }
    }

    private static void mapFaq(Ctx c) {
        Function<String, String> same = Function.identity();
        int total = 0;
        boolean complete = true;
        for (int i = 1; i <= 10; i++) {
            String itemCode = String.format("FAQ.%02d", i);
            c.mapRadioChoice(itemCode, "q" + i, same);
            LocalAnswer a = c.answer(itemCode);
            if (a == null) {
                complete = false;
                continue;
            }
            if (a.isNa()) {
                continue;
            }
            String code = a.optionCode();
            if ("NA".equals(code)) {
                continue;
            }
            total += switch (code == null ? "" : code) {
                case "0" -> 0;
                case "1" -> 1;
                case "2" -> 2;
                case "3" -> 3;
                default -> throw invalid(itemCode + " 选项非法：" + code);
            };
        }
        if (complete) {
            c.number(c.field("total"), BigDecimal.valueOf(total));
        }
    }

    private static void mapEcog(Ctx c) {
        Function<String, String> same = Function.identity();
        int sum = 0;
        boolean complete = true;
        for (int i = 1; i <= 12; i++) {
            String itemCode = String.format("ECOG.%02d", i);
            c.mapRadioChoice(itemCode, "q" + i, same);
            LocalAnswer a = c.answer(itemCode);
            if (a == null) {
                complete = false;
                continue;
            }
            if (a.isNa()) {
                continue;
            }
            String code = a.optionCode();
            if ("NA".equals(code)) {
                continue;
            }
            sum += switch (code == null ? "" : code) {
                case "1" -> 1;
                case "2" -> 2;
                case "3" -> 3;
                case "4" -> 4;
                default -> throw invalid(itemCode + " 选项非法：" + code);
            };
        }
        if (complete) {
            c.number(c.field("item_sum"), BigDecimal.valueOf(sum));
        }
    }

    private static void mapNpi(Ctx c) {
        Function<String, String> same = Function.identity();
        boolean symptomComplete = true;
        boolean distressComplete = true;
        int symptomTotal = 0;
        int distressTotal = 0;
        for (int i = 1; i <= 12; i++) {
            String itemCode = String.format("NPI.%02d", i);
            String prefix = "symptoms[q" + i + "]";
            c.mapRadioChoice(itemCode + ".A", prefix + ".present", same);
            c.mapRadioNumber(itemCode + ".B", prefix + ".frequency", UnifiedResultBuilder::numericCode);
            c.mapRadioNumber(itemCode + ".C", prefix + ".severity", UnifiedResultBuilder::numericCode);
            c.mapRadioNumber(itemCode + ".D", prefix + ".distress", UnifiedResultBuilder::numericCode);
            LocalAnswer a = c.answer(itemCode + ".A");
            if (!present(a)) {
                symptomComplete = false;
                distressComplete = false;
                continue;
            }
            String codeA = a.optionCode();
            if ("1".equals(codeA)) {
                LocalAnswer b = c.answer(itemCode + ".B");
                LocalAnswer sev = c.answer(itemCode + ".C");
                if (present(b) && present(sev)) {
                    int product = numericCode(b.optionCode()).intValueExact()
                            * numericCode(sev.optionCode()).intValueExact();
                    c.number(c.field(prefix + ".product"), BigDecimal.valueOf(product));
                    symptomTotal += product;
                } else {
                    symptomComplete = false;
                }
                LocalAnswer d = c.answer(itemCode + ".D");
                if (present(d)) {
                    distressTotal += numericCode(d.optionCode()).intValueExact();
                } else {
                    distressComplete = false;
                }
            } else if (!"0".equals(codeA)) {
                throw invalid(itemCode + ".A 选项非法：" + codeA);
            }
        }
        if (symptomComplete) {
            c.number(c.field("symptom_total"), BigDecimal.valueOf(symptomTotal));
        }
        if (distressComplete) {
            c.number(c.field("distress_total"), BigDecimal.valueOf(distressTotal));
        }
    }

    private static void mapEss(Ctx c) {
        Function<String, String> same = Function.identity();
        for (int i = 1; i <= 8; i++) {
            c.mapRadioChoice(String.format("ESS.%02d", i), "situations[q" + i + "].response", same);
        }
    }

    private static void mapScen(Ctx c) {
        Function<String, String> same = Function.identity();
        c.mapRadioChoice("SCEN.COG.1", "cognitive_1.severity", same);
        c.mapRadioChoice("SCEN.COG.2", "cognitive_3.severity", same);
        c.mapRadioChoice("SCEN.COG.3", "cognitive_4.severity", same);
        c.mapRadioChoice("SCEN.MOOD.1", "emotional_1.severity", same);
        c.mapRadioChoice("SCEN.MOOD.2", "emotional_2.severity", same);
        c.mapRadioChoice("SCEN.MOOD.3", "emotional_3.severity", same);
    }

    private static void mapRbdsq(Ctx c) {
        Function<String, String> yn = yesNo("Y", "1", "N", "0");
        int total = 0;
        boolean complete = true;
        for (int i = 1; i <= 10; i++) {
            String itemCode = String.format("RBDSQ.%02d", i);
            c.mapRadioChoice(itemCode, "q" + i, yn);
            if (i == 6) {
                continue;
            }
            LocalAnswer a = c.answer(itemCode);
            if (!present(a)) {
                complete = false;
            } else if ("Y".equals(a.optionCode())) {
                total++;
            }
        }
        for (int j = 1; j <= 4; j++) {
            String itemCode = "RBDSQ.06." + j;
            c.mapRadioChoice(itemCode, "q6_" + j, yn);
            LocalAnswer a = c.answer(itemCode);
            if (!present(a)) {
                complete = false;
            } else if ("Y".equals(a.optionCode())) {
                total++;
            }
        }
        if (complete) {
            c.number(c.field("total_score"), BigDecimal.valueOf(total));
        }
    }

    private static void mapPsqi(Ctx c) {
        Function<String, String> same = Function.identity();
        c.mapTimeInput("PSQI.01", "q1");
        c.mapNumberInput("PSQI.02", "q2");
        c.mapTimeInput("PSQI.03", "q3");
        LocalAnswer q4 = c.answer("PSQI.04");
        if (q4 != null) {
            UnifiedField field = c.field("q4");
            if (q4.isNa()) {
                c.missing(field, "na");
            } else {
                c.duration(field, c.numberValue("PSQI.04", q4).multiply(BigDecimal.valueOf(3600)));
            }
        }
        String[] letters = {"A", "B", "C", "D", "E", "F", "G", "H", "I", "J"};
        for (String letter : letters) {
            c.mapRadioChoice("PSQI.05" + letter, "q5" + letter.toLowerCase(Locale.ROOT), same);
        }
        for (int i = 6; i <= 10; i++) {
            c.mapRadioChoice(String.format("PSQI.%02d", i), "q" + i, same);
        }
        String[] partners = {"A", "B", "C", "D", "E"};
        for (String partner : partners) {
            c.mapRadioChoice("PSQI.10" + partner, "partner_" + partner.toLowerCase(Locale.ROOT), same);
        }
        mapPsqiDerived(c);
    }

    private static void mapPsqiDerived(Ctx c) {
        Integer qualityRaw = radioInt(c, "PSQI.06");
        Integer qualityScore = null;
        if (qualityRaw != null) {
            qualityScore = qualityRaw - 1;
            c.number(c.field("sleep_quality_score"), BigDecimal.valueOf(qualityScore));
        }
        Integer latencyScore = null;
        Integer minutesToSleep = numericInputInt(c, "PSQI.02");
        Integer q5a = radioInt(c, "PSQI.05A");
        if (minutesToSleep != null && q5a != null) {
            int minutesScore = minutesToSleep <= 15 ? 0 : minutesToSleep <= 30 ? 1 : minutesToSleep <= 60 ? 2 : 3;
            int sum = minutesScore + (q5a - 1);
            latencyScore = sum <= 0 ? 0 : sum <= 2 ? 1 : sum <= 4 ? 2 : 3;
            c.number(c.field("sleep_latency_score"), BigDecimal.valueOf(latencyScore));
        }
        BigDecimal sleepHours = numberInput(c, "PSQI.04");
        Integer durationScore = null;
        if (sleepHours != null) {
            if (sleepHours.compareTo(BigDecimal.valueOf(7)) > 0) {
                durationScore = 0;
            } else if (sleepHours.compareTo(BigDecimal.valueOf(6)) > 0) {
                durationScore = 1;
            } else if (sleepHours.compareTo(BigDecimal.valueOf(5)) > 0) {
                durationScore = 2;
            } else {
                durationScore = 3;
            }
            c.number(c.field("sleep_duration_score"), BigDecimal.valueOf(durationScore));
        }
        Integer efficiencyScore = null;
        LocalTime bed = timeValue(c, "PSQI.01");
        LocalTime wake = timeValue(c, "PSQI.03");
        if (bed != null && wake != null && sleepHours != null && sleepHours.signum() > 0) {
            int inbedMinutes = wake.getHour() * 60 + wake.getMinute() - (bed.getHour() * 60 + bed.getMinute());
            if (inbedMinutes <= 0) {
                inbedMinutes += 24 * 60;
            }
            BigDecimal effective = sleepHours.multiply(BigDecimal.valueOf(6000));
            BigDecimal inbed = BigDecimal.valueOf(inbedMinutes);
            if (effective.compareTo(inbed.multiply(BigDecimal.valueOf(85))) >= 0) {
                efficiencyScore = 0;
            } else if (effective.compareTo(inbed.multiply(BigDecimal.valueOf(75))) >= 0) {
                efficiencyScore = 1;
            } else if (effective.compareTo(inbed.multiply(BigDecimal.valueOf(65))) >= 0) {
                efficiencyScore = 2;
            } else {
                efficiencyScore = 3;
            }
            c.number(c.field("sleep_efficiency_score"), BigDecimal.valueOf(efficiencyScore));
        }
        Integer disturbanceScore = null;
        boolean disturbanceComplete = true;
        int disturbanceSum = 0;
        for (int i = 1; i <= 9; i++) {
            String letter = String.valueOf((char) ('A' + i));
            Integer value = radioInt(c, "PSQI.05" + letter);
            if (value == null) {
                disturbanceComplete = false;
                continue;
            }
            disturbanceSum += value - 1;
        }
        if (disturbanceComplete) {
            disturbanceScore = disturbanceSum <= 0 ? 0 : disturbanceSum <= 9 ? 1 : disturbanceSum <= 18 ? 2 : 3;
            c.number(c.field("sleep_disturbances_score"), BigDecimal.valueOf(disturbanceScore));
        }
        Integer medicationRaw = radioInt(c, "PSQI.07");
        Integer medicationScore = null;
        if (medicationRaw != null) {
            medicationScore = medicationRaw - 1;
            c.number(c.field("sleeping_medication_score"), BigDecimal.valueOf(medicationScore));
        }
        Integer q8 = radioInt(c, "PSQI.08");
        Integer q9 = radioInt(c, "PSQI.09");
        Integer daytimeScore = null;
        if (q8 != null && q9 != null) {
            int sum = (q8 - 1) + (q9 - 1);
            daytimeScore = sum <= 0 ? 0 : sum <= 2 ? 1 : sum <= 4 ? 2 : 3;
            c.number(c.field("daytime_dysfunction_score"), BigDecimal.valueOf(daytimeScore));
        }
        if (qualityScore != null && latencyScore != null && durationScore != null && efficiencyScore != null
                && disturbanceScore != null && medicationScore != null && daytimeScore != null) {
            int total = qualityScore + latencyScore + durationScore + efficiencyScore
                    + disturbanceScore + medicationScore + daytimeScore;
            c.number(c.field("total_score"), BigDecimal.valueOf(total));
        }
    }

    private static void mapMoca(Ctx c) {
        c.mapRadioNumber("MOCA.EXEC.1", "executive_score", UnifiedResultBuilder::numericCode);
        Integer exec = null;
        LocalAnswer execAnswer = c.answer("MOCA.EXEC.1");
        if (present(execAnswer)) {
            BigDecimal value = numericCode(execAnswer.optionCode());
            if (value == null) {
                throw invalid("MOCA.EXEC.1 选项无法映射：" + execAnswer.optionCode());
            }
            exec = value.intValueExact();
        }
        mapMocaImmediateRecall(c);
        c.mapNumberInput("MOCA.VF.N", "fruit_count");
        Integer fluencyScore = null;
        Integer fruitCount = numericInputInt(c, "MOCA.VF.N");
        if (fruitCount != null) {
            fluencyScore = fruitCount >= 13 ? 2 : fruitCount >= 8 ? 1 : 0;
            c.number(c.field("fluency_score"), BigDecimal.valueOf(fluencyScore));
        }
        Integer orientationScore = mapCorrectFlags(c, "MOCA.OR.%d", 6, "orientation_correct",
                MOCA_ORIENTATION_CODES);
        if (orientationScore != null) {
            c.number(c.field("orientation_score"), BigDecimal.valueOf(orientationScore));
        }
        c.mapNumberInput("MOCA.CALC.N", "calculation_score");
        Integer calculationScore = numericInputInt(c, "MOCA.CALC.N");
        Integer abstractionScore = mapCorrectFlags(c, "MOCA.ABS.%d", 3, "abstraction_correct",
                MOCA_ABSTRACTION_CODES);
        if (abstractionScore != null) {
            c.number(c.field("abstraction_score"), BigDecimal.valueOf(abstractionScore));
        }
        Integer delayedScore = mapCorrectFlags(c, "MOCA.DR.%02d", 5, "recall.free", MOCA_RECALL_CODES);
        if (delayedScore != null) {
            c.number(c.field("delayed_score"), BigDecimal.valueOf(delayedScore));
        }
        c.mapNumberInput("MOCA.VS.N", "visual_count");
        Integer visualScore = null;
        Integer visualCount = numericInputInt(c, "MOCA.VS.N");
        if (visualCount != null) {
            visualScore = visualCount >= 9 ? 3 : visualCount >= 6 ? 2 : visualCount >= 4 ? 1 : 0;
            c.number(c.field("visual_score"), BigDecimal.valueOf(visualScore));
        }
        Integer namingScore = mapCorrectFlags(c, "MOCA.NAM.%d", 4, "naming_correct", MOCA_NAMING_CODES);
        if (namingScore != null) {
            c.number(c.field("naming_score"), BigDecimal.valueOf(namingScore));
        }
        c.mapNumberInput("MOCA.ATT.1", "attention_white_errors");
        Integer attentionWhiteScore = null;
        Integer whiteErrors = numericInputInt(c, "MOCA.ATT.1");
        if (whiteErrors != null) {
            attentionWhiteScore = whiteErrors <= 1 ? 1 : 0;
            c.number(c.field("attention_white_score"), BigDecimal.valueOf(attentionWhiteScore));
        }
        c.mapNumberInput("MOCA.ATT.2", "attention_black_errors");
        Integer attentionBlackScore = null;
        Integer blackErrors = numericInputInt(c, "MOCA.ATT.2");
        if (blackErrors != null) {
            attentionBlackScore = blackErrors <= 2 ? 2 : blackErrors <= 3 ? 1 : 0;
            c.number(c.field("attention_black_score"), BigDecimal.valueOf(attentionBlackScore));
        }
        c.mapTimeInput("MOCA.TIME.START", "timing.started_at");
        c.mapTimeInput("MOCA.TIME.END", "timing.ended_at");
        LocalTime start = timeValue(c, "MOCA.TIME.START");
        LocalTime end = timeValue(c, "MOCA.TIME.END");
        if (start != null && end != null) {
            int minutes = end.getHour() * 60 + end.getMinute() - (start.getHour() * 60 + start.getMinute());
            if (minutes < 0) {
                minutes += 24 * 60;
            }
            c.duration(c.field("timing.elapsed"), BigDecimal.valueOf(minutes * 60L));
        }
        if (exec != null && fluencyScore != null && orientationScore != null && calculationScore != null
                && abstractionScore != null && delayedScore != null && visualScore != null
                && namingScore != null && attentionWhiteScore != null && attentionBlackScore != null) {
            int total = exec + fluencyScore + orientationScore + calculationScore + abstractionScore
                    + delayedScore + visualScore + namingScore + attentionWhiteScore + attentionBlackScore;
            c.number(c.field("total_score"), BigDecimal.valueOf(total));
        }
    }

    private static void mapMocaImmediateRecall(Ctx c) {
        String[] fieldCodes = {"immediate[immediate_1].words", "immediate[immediate_2].words"};
        String[] tags = {"T1", "T2"};
        for (int t = 0; t < tags.length; t++) {
            boolean complete = true;
            boolean anyNa = false;
            List<String> words = new ArrayList<>();
            for (int i = 1; i <= 5; i++) {
                String itemCode = String.format("MOCA.IR.%02d", i);
                LocalAnswer a = c.answer(itemCode);
                if (a == null) {
                    complete = false;
                    continue;
                }
                if (a.isNa()) {
                    anyNa = true;
                    continue;
                }
                JsonNode value = a.value();
                if (value == null || !value.isArray()) {
                    throw invalid(itemCode + " 必须为选项数组");
                }
                boolean hit = false;
                for (JsonNode element : value) {
                    if (!element.isTextual()
                            || (!"T1".equals(element.asText()) && !"T2".equals(element.asText()))) {
                        throw invalid(itemCode + " 选项非法："
                                + (element.isTextual() ? element.asText() : element.toString()));
                    }
                    if (tags[t].equals(element.asText())) {
                        hit = true;
                    }
                }
                if (hit) {
                    words.add(String.valueOf(i));
                }
            }
            UnifiedField field = c.field(fieldCodes[t]);
            if (complete && anyNa) {
                c.missing(field, "na");
            } else if (complete) {
                c.choices(field, words);
            }
        }
    }

    private static void mapLmem(Ctx c) {
        mapStoryGroup(c, "LMEM.I.", 25, LMEM_STORY_CODES, "immediate_story", "immediate_story_score");
        mapStoryGroup(c, "LMEM.I.T", 8, LMEM_THEME_CODES, "immediate_theme", "immediate_theme_score");
        mapStoryGroup(c, "LMEM.D.", 25, LMEM_STORY_CODES, "delayed_story", "delayed_result");
        mapStoryGroup(c, "LMEM.D.T", 8, LMEM_THEME_CODES, "delayed_theme", "delayed_theme_score");
    }

    private static void mapStoryGroup(Ctx c, String itemPrefix, int count, String[] codes,
                                      String choicesField, String scoreField) {
        boolean complete = true;
        boolean anyNa = false;
        List<String> recalled = new ArrayList<>();
        int hits = 0;
        for (int i = 1; i <= count; i++) {
            String itemCode = itemPrefix + String.format("%02d", i);
            LocalAnswer a = c.answer(itemCode);
            if (a == null) {
                complete = false;
                continue;
            }
            if (a.isNa()) {
                anyNa = true;
                continue;
            }
            String code = a.optionCode();
            if ("Y".equals(code)) {
                recalled.add(codes[i - 1]);
                hits++;
            } else if (!"N".equals(code)) {
                throw invalid(itemCode + " 选项非法：" + code);
            }
        }
        UnifiedField field = c.field(choicesField);
        if (complete && anyNa) {
            c.missing(field, "na");
        } else if (complete) {
            c.choices(field, recalled);
            c.number(c.field(scoreField), BigDecimal.valueOf(hits));
        }
    }

    private static void mapScdF(Ctx c) {
        mapOptionalText(c, "SCD.F1", "chief_complaint");
        mapOptionalText(c, "SCD.F3", "cognitive_manifestations");
        mapOptionalText(c, "SCD.F4", "bpsd");
    }

    private static void mapOptionalText(Ctx c, String itemCode, String fieldCode) {
        LocalAnswer answer = c.answer(itemCode);
        if (answer == null) {
            return;
        }
        UnifiedField field = c.field(fieldCode);
        if (answer.isNa()) {
            c.missing(field, "na");
            return;
        }
        JsonNode value = answer.value();
        if (value == null || !value.isTextual()) {
            throw invalid(itemCode + " 必须为文本");
        }
        if (value.asText().trim().isEmpty()) {
            return;
        }
        c.text(field, value.asText());
    }

    private static void mapScdG(Ctx c) {
        Function<String, String> same = Function.identity();
        for (int i = 1; i <= 6; i++) {
            c.mapRadioChoice("SCD.G" + i, "g" + i, same);
        }
    }

    private static Integer mapCorrectFlags(Ctx c, String itemFormat, int count, String fieldCode, String[] codes) {
        boolean complete = true;
        boolean anyNa = false;
        List<String> correct = new ArrayList<>();
        int correctCount = 0;
        for (int i = 1; i <= count; i++) {
            String itemCode = String.format(itemFormat, i);
            LocalAnswer a = c.answer(itemCode);
            if (a == null) {
                complete = false;
                continue;
            }
            if (a.isNa()) {
                anyNa = true;
                continue;
            }
            String code = a.optionCode();
            if ("1".equals(code)) {
                correct.add(codes[i - 1]);
                correctCount++;
            } else if (!"0".equals(code)) {
                throw invalid(itemCode + " 选项非法：" + code);
            }
        }
        UnifiedField field = c.field(fieldCode);
        if (complete && anyNa) {
            c.missing(field, "na");
            return null;
        }
        if (!complete) {
            return null;
        }
        c.choices(field, correct);
        return correctCount;
    }

    private static BigDecimal numericCode(String code) {
        if (code == null) {
            return null;
        }
        try {
            return new BigDecimal(code);
        } catch (NumberFormatException e) {
            return null;
        }
    }

    private static Integer radioInt(Ctx c, String itemCode) {
        LocalAnswer a = c.answer(itemCode);
        if (!present(a)) {
            return null;
        }
        BigDecimal value = numericCode(a.optionCode());
        if (value == null) {
            throw invalid(itemCode + " 选项无法映射：" + a.optionCode());
        }
        return value.intValueExact();
    }

    private static BigDecimal numberInput(Ctx c, String itemCode) {
        LocalAnswer a = c.answer(itemCode);
        if (!present(a)) {
            return null;
        }
        return c.numberValue(itemCode, a);
    }

    private static Integer numericInputInt(Ctx c, String itemCode) {
        BigDecimal value = numberInput(c, itemCode);
        if (value == null) {
            return null;
        }
        try {
            return value.intValueExact();
        } catch (ArithmeticException e) {
            throw invalid(itemCode + " 必须为整数");
        }
    }

    private static LocalTime timeValue(Ctx c, String itemCode) {
        LocalAnswer a = c.answer(itemCode);
        if (!present(a)) {
            return null;
        }
        JsonNode value = a.value();
        if (value == null || !value.isTextual()) {
            throw invalid(itemCode + " 必须为时间文本");
        }
        return parseTime(itemCode, value.asText());
    }

    private static LocalTime parseTime(String itemCode, String raw) {
        try {
            return LocalTime.parse(raw, TIME_FORMAT);
        } catch (RuntimeException e) {
            throw invalid(itemCode + " 时间格式非法：" + raw);
        }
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

        void time(UnifiedField field, String raw) {
            if (!"time".equals(field.valueType())) {
                throw new IllegalStateException("映射值类型不符：" + field.fieldCode());
            }
            LocalTime parsed = parseTime(field.fieldCode(), raw);
            addRow(field, "answered", jsonString(TIME_FORMAT.format(parsed)), null);
        }

        void mapTimeInput(String itemCode, String fieldCode) {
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
                throw invalid(itemCode + " 必须为时间文本");
            }
            time(field, value.asText());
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
