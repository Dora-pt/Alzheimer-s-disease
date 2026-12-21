package com.adscale.unified;

import com.fasterxml.jackson.databind.JsonNode;

public record LocalAnswer(String itemCode, JsonNode value, String optionCode, boolean isNa) {
}
