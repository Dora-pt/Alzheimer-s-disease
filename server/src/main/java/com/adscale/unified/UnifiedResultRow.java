package com.adscale.unified;

public record UnifiedResultRow(
        String fieldCode,
        String occurrenceKey,
        String purpose,
        String valueType,
        String valueJson,
        String answerState,
        String optionCode
) {
}
