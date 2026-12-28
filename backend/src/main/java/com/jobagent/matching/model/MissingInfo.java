package com.jobagent.matching.model;

/**
 * 无法确定的原因。
 *
 * @author Sean
 * @date 2026/12/28
 */
public enum MissingInfo {
    /** 用户没有填写 */
    PROFILE,
    /** 招聘信息不明确 */
    POSTING,
    /** 本工具不收集该项信息 */
    NOT_ASKED
}
