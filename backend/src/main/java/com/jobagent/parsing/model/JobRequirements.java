package com.jobagent.parsing.model;

import com.jobagent.parsing.model.ExtractionResult.JobRow;
import java.util.List;

/**
 * 一个岗位拆分后的条件。
 *
 * @param sourceText 岗位的全部要求原文，各项前加字段名称；没有要求时为空字符串
 * @param conditions 通过核对的条件
 * @param problems   未通过核对或拆分失败的说明；非空时条件可能不全，匹配时不能判为“符合”
 * @author Sean
 * @date 2026/12/25
 */
public record JobRequirements(JobRow job, String sourceText, List<Condition> conditions,
        List<String> problems) {
}
