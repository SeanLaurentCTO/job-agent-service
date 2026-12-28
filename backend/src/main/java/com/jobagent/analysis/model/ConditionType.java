package com.jobagent.analysis.model;

import com.jobagent.parsing.model.Condition;
import java.util.Arrays;

/**
 * 返回给前端的条件类型，与接口约定一致。
 *
 * @author Sean
 * @date 2026/12/28
 */
public enum ConditionType {
    /** 最低学历 */
    EDUCATION(Condition.EDUCATION),
    /** 专业或专业类 */
    MAJOR(Condition.MAJORS),
    /** 毕业年份 */
    GRADUATION_YEAR(Condition.GRADUATE_YEARS),
    /** 工作权利 */
    WORK_RIGHTS(Condition.WORK_RIGHTS),
    /** 最低工作年数 */
    EXPERIENCE(Condition.EXPERIENCE),
    /** 年龄上限 */
    MAX_AGE(Condition.MAX_AGE),
    /** 证书、职称、职业资格 */
    CERTIFICATE(Condition.CERTIFICATE),
    /** 政治面貌 */
    POLITICAL_STATUS(Condition.POLITICAL_STATUS);

    /** 解析模块中的类型名称 */
    private final String parsingType;

    ConditionType(String parsingType) {
        this.parsingType = parsingType;
    }

    public static ConditionType of(String parsingType) {
        return Arrays.stream(values()).filter(type -> type.parsingType.equals(parsingType)).findFirst()
                .orElseThrow(() -> new IllegalArgumentException("未知的条件类型：" + parsingType));
    }
}
