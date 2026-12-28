package com.jobagent.matching.model;

import java.util.List;

/**
 * 一个岗位的匹配结果。
 *
 * @author Sean
 * @date 2026/12/28
 */
public record JobMatchVO(String jobId, Verdict verdict, String summary, List<CheckVO> checks) {
}
