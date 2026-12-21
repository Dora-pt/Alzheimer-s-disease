package com.adscale.unified;

import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class UnifiedDictionaryTest {

    private final UnifiedDictionary dictionary = new UnifiedDictionary();

    @Test
    void loadsFullDictionaryFromClasspath() {
        assertThat(dictionary.scaleCount()).isEqualTo(26);
        assertThat(dictionary.fieldCount()).isEqualTo(943);

        UnifiedField im1 = dictionary.field("cdr", "im_1");
        assertThat(im1.core()).isTrue();
        assertThat(im1.valueType()).isEqualTo("choice");
        assertThat(im1.option("1").label()).isEqualTo("否");

        UnifiedField ic1 = dictionary.field("cdr", "ic_1");
        assertThat(ic1.option("9").missingState()).isEqualTo("not_applicable");

        UnifiedField io1 = dictionary.field("cdr", "io_1");
        assertThat(io1.option("9").missingState()).isEqualTo("unknown");

        UnifiedField hand = dictionary.field("handedness", "movements[write].hand");
        assertThat(hand.options()).extracting(UnifiedOption::code)
                .containsExactly("2/0", "1/1", "0/2");

        UnifiedField a92 = dictionary.field("baseline_profile", "a9_2");
        assertThat(a92.exclusive()).containsExactly("6");
        assertThat(a92.allowEmpty()).isFalse();
        assertThat(a92.option("6").label()).isEqualTo("不适用（NA）");

        UnifiedField q8 = dictionary.field("adas_cog", "q8_score");
        assertThat(q8.purpose()).isEqualTo("rating");
        assertThat(q8.valueType()).isEqualTo("number");
        assertThat(q8.minimum()).isEqualByComparingTo(BigDecimal.ZERO);
        assertThat(q8.maximum()).isEqualByComparingTo(BigDecimal.valueOf(5));
        assertThat(q8.decimals()).isEqualTo(0);
    }

    @Test
    void unknownScaleReturnsNull() {
        assertThat(dictionary.fieldsOf("no_such_scale")).isNull();
        assertThat(dictionary.field("no_such_scale", "x")).isNull();
        assertThat(dictionary.field("cdr", "no_such_field")).isNull();
    }

    @Test
    void optionLookupOrderAndExclusive() {
        UnifiedField im6 = dictionary.field("cdr", "im_6");
        assertThat(im6.optionIndex("1")).isLessThan(im6.optionIndex("3"));
        assertThat(im6.optionIndex("missing")).isEqualTo(Integer.MAX_VALUE);
        assertThat(im6.option("missing")).isNull();
        assertThat(im6.isExclusive("1")).isFalse();

        Map<String, UnifiedField> cdr = dictionary.fieldsOf("cdr");
        assertThat(cdr).isNotEmpty();
        List<String> exclusive = dictionary.field("baseline_profile", "a9_2").exclusive();
        assertThat(exclusive).containsExactly("6");
    }

    @Test
    void rejectsDuplicateFieldDefinition() {
        String csv = "scale_code,title,field_code,label,source_page,source_no,core,purpose,value_type,"
                + "unit,minimum,maximum,decimals,allow_empty,exclusive,options,levels\n"
                + "demo,演示,f1,字段1,1,1,1,response,choice,,,,,,,,\n"
                + "demo,演示,f1,字段2,1,2,1,response,choice,,,,,,,,\n";
        assertThatThrownBy(() -> new UnifiedDictionary(csv))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("demo.f1");
    }
}
