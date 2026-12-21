package com.adscale.service;

import com.adscale.entity.Scale;
import com.adscale.mapper.ScaleMapper;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class ScaleServiceTest {

    @Test
    void normsReturnsScoringNormsForReferenceOnly() {
        ScaleMapper mapper = mock(ScaleMapper.class);
        ScaleService service = new ScaleService(mapper, new ObjectMapper(), mock(ScaleDefinitionAdapter.class));
        Scale scale = new Scale();
        scale.setScaleCode("H7-GDS");
        scale.setScaleVersion("1.0");
        scale.setStatus(1);
        scale.setDefinition("{\"scaleCode\":\"H7-GDS\",\"sections\":[],\"scoring\":{\"mode\":\"reverse\","
                + "\"items\":\"*\",\"reverseItems\":[],\"norms\":["
                + "{\"type\":\"range\",\"from\":0,\"to\":4,\"label\":\"正常\"}]}}");
        when(mapper.selectOne(any())).thenReturn(scale);

        List<Object> norms = service.norms("H7-GDS", null);

        assertThat(norms).hasSize(1);
        assertThat(norms.get(0).toString()).contains("正常");
    }

    @Test
    void normsIsEmptyWhenScaleHasNoScoring() {
        ScaleMapper mapper = mock(ScaleMapper.class);
        ScaleService service = new ScaleService(mapper, new ObjectMapper(), mock(ScaleDefinitionAdapter.class));
        Scale scale = new Scale();
        scale.setScaleCode("H4-VFT");
        scale.setScaleVersion("1.0");
        scale.setStatus(1);
        scale.setDefinition("{\"scaleCode\":\"H4-VFT\",\"sections\":[]}");
        when(mapper.selectOne(any())).thenReturn(scale);

        assertThat(service.norms("H4-VFT", null)).isEmpty();
    }
}
