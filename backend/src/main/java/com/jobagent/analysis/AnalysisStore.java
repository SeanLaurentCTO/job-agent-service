package com.jobagent.analysis;

import com.jobagent.analysis.model.Analysis;
import com.jobagent.analysis.model.AnalysisResult;
import com.jobagent.analysis.model.AnalysisStage;
import com.jobagent.analysis.model.SourceType;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;

/**
 * 在内存中保存分析结果，限制保留的时间和数量。重启后全部消失。
 *
 * @author Sean
 * @date 2026/12/28
 */
public class AnalysisStore {

    /** 分析结束后保留多久 */
    static final Duration RETENTION = Duration.ofHours(1);

    /** 最多保留多少个分析，超过时先清除最早提交且已结束的 */
    static final int MAX_SIZE = 50;

    private final Clock clock;

    /** 按提交顺序保存 */
    private final Map<String, Analysis> analyses = new LinkedHashMap<>();

    public AnalysisStore(Clock clock) {
        this.clock = clock;
    }

    /** 新建一个进行中的分析，返回不可猜测的编号。 */
    public synchronized String create(SourceType sourceType, String sourceName) {
        removeExpired();
        if (analyses.size() >= MAX_SIZE) {
            analyses.values().stream().filter(analysis -> analysis.result() != null).findFirst()
                    .ifPresent(oldest -> analyses.remove(oldest.id()));
        }
        String id = UUID.randomUUID().toString();
        analyses.put(id, new Analysis(id, sourceType, sourceName,
                AnalysisStage.FINDING_JOBS, clock.instant(), null, null));
        return id;
    }

    public synchronized void updateStage(String id, AnalysisStage stage) {
        analyses.computeIfPresent(id, (key, a) ->
                new Analysis(id, a.sourceType(), a.sourceName(), stage, a.startedAt(), null, null));
    }

    public synchronized void finish(String id, AnalysisResult result) {
        analyses.computeIfPresent(id, (key, a) ->
                new Analysis(id, a.sourceType(), a.sourceName(), null, a.startedAt(), clock.instant(), result));
    }

    /** 不存在或已过期时返回 null。 */
    public synchronized Analysis get(String id) {
        removeExpired();
        return analyses.get(id);
    }

    /** 从提交到现在或到结束的秒数。 */
    public long elapsedSeconds(Analysis analysis) {
        Instant end = analysis.finishedAt() == null ? clock.instant() : analysis.finishedAt();
        return Duration.between(analysis.startedAt(), end).toSeconds();
    }

    // shortcut: 只在读写时清理，没有请求时过期结果仍占内存，但不超过 MAX_SIZE 个；部署到公网前改为定时清理
    private void removeExpired() {
        Instant limit = clock.instant().minus(RETENTION);
        analyses.values().removeIf(a -> a.finishedAt() != null && a.finishedAt().isBefore(limit));
    }
}
