package com.jobagent.analysis.model;

/**
 * 分析进行到哪一步。
 *
 * @author Sean
 * @date 2026/12/28
 */
public enum AnalysisStage {
    /** 识别表格结构并提取岗位 */
    FINDING_JOBS,
    /** 拆分任职要求 */
    READING_REQUIREMENTS
}
