package com.jobagent.analysis.model;

import org.springframework.http.HttpStatus;

/**
 * 返回给前端的错误码和英文说明，与接口约定一致。
 *
 * @author Sean
 * @date 2026/12/28
 */
public enum ErrorCode {
    /** 请求缺少字段或格式不对 */
    INVALID_REQUEST(HttpStatus.BAD_REQUEST, "The request is invalid. Please check your input and try again."),
    /** 空文件 */
    FILE_EMPTY(HttpStatus.BAD_REQUEST, "This file is empty. Please upload a file with job listings."),
    /** 扩展名不是 .xls 或 .xlsx */
    FILE_TYPE_UNSUPPORTED(HttpStatus.BAD_REQUEST, "Only .xls and .xlsx files are supported."),
    /** 文件损坏或加密 */
    FILE_UNREADABLE(HttpStatus.BAD_REQUEST,
            "We couldn't read this file. Please upload a valid .xls or .xlsx file."),
    /** 文件过大 */
    FILE_TOO_LARGE(HttpStatus.CONTENT_TOO_LARGE, "This file is larger than 10 MB. Please upload a smaller file."),
    /** 编号不存在或已清除 */
    ANALYSIS_NOT_FOUND(HttpStatus.NOT_FOUND, "This analysis doesn't exist or has expired. Please start a new one."),
    /** 分析没有成功完成，不能匹配 */
    ANALYSIS_NOT_READY(HttpStatus.CONFLICT,
            "This analysis hasn't finished successfully, so jobs can't be checked yet."),
    /** 同时进行的分析过多 */
    TOO_MANY_ANALYSES(HttpStatus.TOO_MANY_REQUESTS,
            "Too many analyses are running. Please try again in a moment."),
    /** 模型服务出错，只出现在分析结果的 error 中 */
    MODEL_UNAVAILABLE(HttpStatus.INTERNAL_SERVER_ERROR,
            "The AI service is unavailable right now. Please try again later."),
    /** 模型超时，只出现在分析结果的 error 中 */
    MODEL_TIMEOUT(HttpStatus.INTERNAL_SERVER_ERROR, "The AI service took too long to respond. Please try again."),
    /** 没有找到岗位，只出现在分析结果的 error 中 */
    NO_JOBS_FOUND(HttpStatus.INTERNAL_SERVER_ERROR,
            "We couldn't find any jobs. Please check that your input includes at least one job title."),
    /** 其他错误，不返回内部细节 */
    INTERNAL_ERROR(HttpStatus.INTERNAL_SERVER_ERROR, "Something went wrong on our side. Please try again.");

    private final HttpStatus httpStatus;
    private final String message;

    ErrorCode(HttpStatus httpStatus, String message) {
        this.httpStatus = httpStatus;
        this.message = message;
    }

    public HttpStatus httpStatus() {
        return httpStatus;
    }

    public ErrorVO toVO() {
        return new ErrorVO(name(), message);
    }
}
