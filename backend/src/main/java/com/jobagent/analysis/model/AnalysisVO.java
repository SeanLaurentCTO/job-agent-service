package com.jobagent.analysis.model;

import java.util.List;

/**
 * 一次分析的进度和结果。
 *
 * @param stage 仅进行中时有值
 * @param error 仅失败时有值
 * @author Sean
 * @date 2026/12/28
 */
public record AnalysisVO(
        String id,
        SourceType sourceType,
        String sourceName,
        AnalysisStatus status,
        AnalysisStage stage,
        Long elapsedSeconds,
        ErrorVO error,
        List<String> notices,
        List<JobVO> jobs) {
}
