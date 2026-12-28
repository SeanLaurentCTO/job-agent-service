package com.jobagent.parsing;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.LocalDate;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

/**
 * 字段转换测试。
 *
 * @author Sean
 * @date 2026/12/23
 */
class FieldParserTest {

    @ParameterizedTest
    @CsvSource({"3,3", "３人,3", "12 名,12", "若干,", "3-5,", "约3人,"})
    void parsesHeadcount(String text, Integer expected) {
        assertThat(FieldParser.headcount(text)).isEqualTo(expected);
    }

    @ParameterizedTest
    @CsvSource({
        "大专及以上,ASSOCIATE", "大学本科及以上,BACHELOR", "硕士研究生及以上,MASTER", "研究生,MASTER",
        "博士研究生,DOCTOR", "不限,", "本科及以上（硕士优先）,", "硕士及以下,", "硕士优先,",
        "硕士研究生者佳,"})
    void parsesEducationOnlyWhenUnambiguous(String text, String expected) {
        assertThat(FieldParser.minEducation(text)).isEqualTo(expected);
    }

    @ParameterizedTest
    @ValueSource(strings = {"2026/12/31", "2026-12-31", "2026.12.31", "2026 年 12 月 31 日"})
    void parsesDate(String text) {
        assertThat(FieldParser.date(text)).isEqualTo(LocalDate.of(2026, 12, 31));
    }

    @Test
    void leavesUnclearDatesEmpty() {
        assertThat(FieldParser.date("招满为止")).isNull();
        assertThat(FieldParser.date("2026/2/30")).isNull();
    }
}
