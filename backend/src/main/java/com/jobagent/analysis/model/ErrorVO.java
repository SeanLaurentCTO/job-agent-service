package com.jobagent.analysis.model;

/**
 * 统一的错误内容。
 *
 * @param code    {@link ErrorCode} 的名称
 * @param message 英文说明
 * @author Sean
 * @date 2026/12/28
 */
public record ErrorVO(String code, String message) {
}
