package com.jobagent.analysis.model;

import java.util.List;

/**
 * 一个岗位及其条件。
 *
 * @param id         在本次分析中的序号，从 1 开始
 * @param sheetName  子表名，只有 Excel 有值，rowNo 相同
 * @param sourceText 要求原文
 * @param complete   false 表示条件可能没有拆全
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
        List<ConditionVO> conditions) {
}
