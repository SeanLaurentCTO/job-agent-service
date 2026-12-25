package com.jobagent.parsing.model;

import java.util.List;

/**
 * 一批岗位的条件拆分结果和用量。
 *
 * @param jobs             与传入的岗位顺序一致
 * @param promptTokens     输入 token，全部调用累计
 * @param completionTokens 输出 token，全部调用累计
 * @author Sean
 * @date 2026/12/25
 */
public record RequirementOutcome(List<JobRequirements> jobs, int promptTokens, int completionTokens) {
}
