package com.jobagent.crawl.dao;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.jobagent.crawl.model.SourceDO;
import org.apache.ibatis.annotations.Mapper;

/**
 * 数据源的数据访问。
 *
 * @author Sean
 * @date 2026/12/23
 */
@Mapper
public interface SourceMapper extends BaseMapper<SourceDO> {
}
