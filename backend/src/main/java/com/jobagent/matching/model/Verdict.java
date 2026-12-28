package com.jobagent.matching.model;

/**
 * 一个岗位的总结论。
 *
 * @author Sean
 * @date 2026/12/28
 */
public enum Verdict {
    /** 能核对的条件全部满足 */
    ELIGIBLE,
    /** 至少一项明确不满足 */
    NOT_ELIGIBLE,
    /** 信息不足或含义不明确，需要用户核对 */
    UNCLEAR
}
