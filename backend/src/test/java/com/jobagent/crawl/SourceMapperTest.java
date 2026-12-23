package com.jobagent.crawl;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.transaction.annotation.Transactional;

/** 需要先启动 compose.yaml 中的 PostgreSQL；事务会回滚，不留测试数据。 */
@SpringBootTest
@Transactional
class SourceMapperTest {

    @Autowired
    SourceMapper mapper;

    @Test
    void createsReadsUpdatesAndDeletes() {
        Source source = new Source();
        source.setName("测试来源");
        source.setBaseUrl("https://crud-test.invalid");
        assertThat(mapper.insert(source)).isEqualTo(1);
        assertThat(source.getId()).isNotNull();

        Source saved = mapper.selectById(source.getId());
        assertThat(saved.getName()).isEqualTo("测试来源");
        assertThat(saved.getBaseUrl()).isEqualTo("https://crud-test.invalid");
        assertThat(saved.getEnabled()).isTrue();

        saved.setEnabled(false);
        assertThat(mapper.updateById(saved)).isEqualTo(1);
        assertThat(mapper.selectById(source.getId()).getEnabled()).isFalse();

        assertThat(mapper.deleteById(source.getId())).isEqualTo(1);
        assertThat(mapper.selectById(source.getId())).isNull();
    }
}
