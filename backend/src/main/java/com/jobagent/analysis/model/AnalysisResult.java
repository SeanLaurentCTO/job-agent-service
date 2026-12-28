package com.jobagent.analysis.model;

import java.util.List;

/**
 * 分析结束后的结果。
 *
 * @param error 不为空表示失败
 * @author Sean
 * @date 2026/12/28
 */
public record AnalysisResult(ErrorCode error, List<String> notices, List<JobVO> jobs) {
}
