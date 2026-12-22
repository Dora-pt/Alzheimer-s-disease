package com.adscale.unified;

import java.math.BigDecimal;
import java.util.List;

public record UnifiedField(
        String scaleCode,
        String title,
        String fieldCode,
        String label,
        boolean core,
        String purpose,
        String valueType,
        BigDecimal minimum,
        BigDecimal maximum,
        Integer decimals,
        boolean allowEmpty,
        List<String> exclusive,
        List<UnifiedOption> options,
        List<UnifiedLevel> levels
) {

    public UnifiedOption option(String code) {
        for (UnifiedOption option : options) {
            if (option.code().equals(code)) {
                return option;
            }
        }
        return null;
    }

    public boolean isExclusive(String code) {
        return exclusive.contains(code);
    }

    public int optionIndex(String code) {
        for (int i = 0; i < options.size(); i++) {
            if (options.get(i).code().equals(code)) {
                return i;
            }
        }
        return Integer.MAX_VALUE;
    }
}
