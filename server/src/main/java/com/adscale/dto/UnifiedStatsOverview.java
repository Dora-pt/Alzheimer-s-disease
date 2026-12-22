package com.adscale.dto;

import java.util.List;

public record UnifiedStatsOverview(List<ScaleCount> scales, List<HospitalCount> hospitals) {

    public record ScaleCount(String scaleCode, String title, long responseCount, long patientCount) {
    }

    public record HospitalCount(String hospitalId, String siteName, long responseCount, long patientCount) {
    }
}
