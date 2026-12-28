package com.jobagent.analysis;

import static org.assertj.core.api.Assertions.assertThat;

import com.jobagent.analysis.model.AnalysisResult;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import org.junit.jupiter.api.Test;

/**
 * 内存保存的时间和数量限制测试。
 *
 * @author Sean
 * @date 2026/12/28
 */
class AnalysisStoreTest {

    private static final AnalysisResult RESULT = new AnalysisResult(null, List.of(), List.of());

    private Instant now = Instant.parse("2026-12-28T00:00:00Z");
    private final AnalysisStore store = new AnalysisStore(new Clock() {
        @Override
        public ZoneOffset getZone() {
            return ZoneOffset.UTC;
        }

        @Override
        public Clock withZone(java.time.ZoneId zone) {
            return this;
        }

        @Override
        public Instant instant() {
            return now;
        }
    });

    @Test
    void removesFinishedAnalysesAfterRetention() {
        String finished = store.create("a.xlsx");
        String running = store.create("b.xlsx");
        now = now.plusSeconds(20);
        store.finish(finished, RESULT);
        now = now.plus(AnalysisStore.RETENTION);
        assertThat(store.elapsedSeconds(store.get(finished))).isEqualTo(20);

        now = now.plus(Duration.ofSeconds(1));
        assertThat(store.get(finished)).isNull();
        assertThat(store.get(running)).isNotNull();
    }

    @Test
    void removesOldestFinishedAnalysisWhenFull() {
        String running = store.create("running.xlsx");
        String oldest = store.create("oldest.xlsx");
        store.finish(oldest, RESULT);
        for (int i = 2; i < AnalysisStore.MAX_SIZE; i++) {
            store.finish(store.create(i + ".xlsx"), RESULT);
        }
        assertThat(store.get(oldest)).isNotNull();

        store.create("new.xlsx");
        assertThat(store.get(oldest)).isNull();
        assertThat(store.get(running)).isNotNull();
    }
}
