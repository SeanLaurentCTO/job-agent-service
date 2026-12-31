package com.jobagent.analysis.model;

import com.fasterxml.jackson.annotation.JsonIgnore;
import java.util.List;

/**
 * 一个岗位及其条件。
 *
 * @param id         在本次分析中的序号，从 1 开始
 * @param sheetName  子表名，只有 Excel 有值，rowNo 相同
 * @param sourceText 要求原文
 * @param complete   false 表示条件可能没有拆全
 * @param minAges    原文写明的年龄下限，只供匹配使用，不返回给前端；0 表示有下限但读不出数字
 * @author Sean
 * @date 2026/12/28
 */
public record JobVO(
        String id,
        String title,
        String employer,
        String location,
        String sheetName,
        Integer rowNo,
        String sourceText,
        Boolean complete,
        List<ConditionVO> conditions,
        @JsonIgnore List<Integer> minAges) {
}
