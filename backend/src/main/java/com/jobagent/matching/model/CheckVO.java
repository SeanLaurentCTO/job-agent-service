package com.jobagent.matching.model;

import com.jobagent.analysis.model.ConditionType;
import java.util.List;

/**
 * 单项条件的结论、原因和原文。
 *
 * @param missingInfo 仅 result 为 UNCLEAR 时有值
 * @author Sean
 * @date 2026/12/28
 */
public record CheckVO(
        ConditionType type,
        CheckResult result,
        String reason,
        MissingInfo missingInfo,
        List<String> evidence) {
}
