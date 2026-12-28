package com.jobagent.analysis.model;

/**
 * 分析状态。
 *
 * @author Sean
 * @date 2026/12/28
 */
public enum AnalysisStatus {
    /** 正在分析 */
    RUNNING,
    /** 已得到岗位，部分岗位的条件可能不全 */
    COMPLETED,
    /** 没有得到任何岗位 */
    FAILED
}
