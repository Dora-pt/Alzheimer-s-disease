package com.adscale.unified;

import java.util.List;

public record UnifiedResultPayload(String scaleCode, List<UnifiedResultRow> rows) {
}
