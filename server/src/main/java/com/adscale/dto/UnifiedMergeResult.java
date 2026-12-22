package com.adscale.dto;

import java.util.List;

public record UnifiedMergeResult(
        int totalResponses,
        int inserted,
        int updated,
        int unchanged,
        List<Conflict> conflicts,
        List<Conflict> stale
) {
    public record Conflict(String hospitalId, String responseId, long localRevision,
                           long incomingRevision, String reason) {
    }
}
