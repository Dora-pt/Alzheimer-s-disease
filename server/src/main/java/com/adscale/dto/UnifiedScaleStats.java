package com.adscale.dto;

import java.math.BigDecimal;
import java.util.List;

public record UnifiedScaleStats(
        String scaleCode,
        String title,
        long responseCount,
        long patientCount,
        List<FieldStats> fields
) {

    public record FieldStats(
            String fieldCode,
            String label,
            String purpose,
            String valueType,
            boolean core,
            long answeredCount,
            BigDecimal completionRate,
            BigDecimal mean,
            BigDecimal min,
            BigDecimal max,
            long missingCount,
            List<DistributionItem> distribution
    ) {
    }

    public record DistributionItem(String code, String label, long count) {
    }
}
