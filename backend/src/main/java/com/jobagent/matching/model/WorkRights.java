package com.jobagent.matching.model;

/**
 * 用户在岗位所在国家的工作权利。
 *
 * @author Sean
 * @date 2026/12/28
 */
public enum WorkRights {
    /** 公民 */
    CITIZEN,
    /** 永久居民 */
    PERMANENT_RESIDENT,
    /** 签证允许不受限工作 */
    FULL_WORK_RIGHTS,
    /** 有工时或期限限制 */
    LIMITED_WORK_RIGHTS,
    /** 需要雇主担保 */
    NEEDS_SPONSORSHIP
}
