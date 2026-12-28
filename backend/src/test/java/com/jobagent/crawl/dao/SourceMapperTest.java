package com.jobagent.crawl.dao;

import static org.assertj.core.api.Assertions.assertThat;

import com.jobagent.crawl.model.SourceDO;
import java.time.OffsetDateTime;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.transaction.annotation.Transactional;

/**
 * 数据源增删改查测试。需要先启动 compose.yaml 中的 PostgreSQL；事务会回滚，不留测试数据。
 *
 * @author Sean
 * @date 2026/12/23
 */
// 本测试不调用模型，填占位值后没有 Key 也能运行
@SpringBootTest(properties = "spring.ai.dashscope.api-key=not-used")
@ActiveProfiles("db")
@Transactional
class SourceMapperTest {

    @Autowired
    SourceMapper mapper;

    @Autowired
    JdbcTemplate jdbc;

    @Test
    void createsReadsUpdatesAndDeletes() {
        SourceDO source = new SourceDO();
        source.setName("测试来源");
        source.setBaseUrl("https://crud-test.invalid");
        assertThat(mapper.insert(source)).isEqualTo(1);
        assertThat(source.getId()).isNotNull();

        SourceDO saved = mapper.selectById(source.getId());
        assertThat(saved.getName()).isEqualTo("测试来源");
        assertThat(saved.getBaseUrl()).isEqualTo("https://crud-test.invalid");
        assertThat(saved.getEnabled()).isTrue();

        saved.setEnabled(false);
        assertThat(mapper.updateById(saved)).isEqualTo(1);
        assertThat(mapper.selectById(source.getId()).getEnabled()).isFalse();

        assertThat(mapper.deleteById(source.getId())).isEqualTo(1);
        assertThat(mapper.selectById(source.getId())).isNull();
    }

    @Test
    void refreshesUpdateTimeButKeepsCreateTime() {
        SourceDO source = new SourceDO();
        source.setName("测试来源");
        source.setBaseUrl("https://audit-test.invalid");
        mapper.insert(source);
        // now() 在同一事务内不变，所以先把时间改到过去
        jdbc.update("UPDATE source SET create_time = '2000-01-01Z', update_time = '2000-01-01Z' WHERE id = ?",
                source.getId());

        SourceDO change = new SourceDO();
        change.setId(source.getId());
        change.setName("新名称");
        mapper.updateById(change);

        SourceDO saved = mapper.selectById(source.getId());
        OffsetDateTime past = OffsetDateTime.parse("2000-01-01T00:00:00Z");
        assertThat(saved.getCreateTime()).isAtSameInstantAs(past);
        assertThat(saved.getUpdateTime()).isAfter(past);
        assertThat(saved.getName()).isEqualTo("新名称");
    }
}
