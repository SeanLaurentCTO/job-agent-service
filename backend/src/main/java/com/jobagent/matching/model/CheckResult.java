package com.jobagent.matching.model;

/**
 * 单项条件的结论。
 *
 * @author Sean
 * @date 2026/12/28
 */
public enum CheckResult {
    /** 满足 */
    MET,
    /** 不满足 */
    NOT_MET,
    /** 无法确定 */
    UNCLEAR,
    /** 招聘方没有写必须条件 */
    NOT_STATED
}
