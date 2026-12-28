package com.jobagent.analysis.model;

/**
 * 岗位的一个条件。
 *
 * @param relaxable 原文写明可以放宽
 * @param evidence  原文片段
 * @author Sean
 * @date 2026/12/28
 */
public record ConditionVO(ConditionType type, String value, Boolean required, Boolean relaxable, String evidence) {
}
