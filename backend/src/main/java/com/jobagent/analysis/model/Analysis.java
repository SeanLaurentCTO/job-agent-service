package com.jobagent.analysis.model;

import java.time.Instant;

/**
 * 内存中的一次分析。
 *
 * @param result     进行中时为空
 * @param finishedAt 进行中时为空
 * @author Sean
 * @date 2026/12/28
 */
public record Analysis(
        String id,
        String sourceName,
        AnalysisStage stage,
        Instant startedAt,
        Instant finishedAt,
        AnalysisResult result) {
}
