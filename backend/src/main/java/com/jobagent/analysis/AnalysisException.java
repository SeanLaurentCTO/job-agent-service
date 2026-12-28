package com.jobagent.analysis;

import com.jobagent.analysis.model.ErrorCode;

/**
 * 可以直接告诉用户的错误，由统一异常处理转换为错误码。
 *
 * @author Sean
 * @date 2026/12/28
 */
public class AnalysisException extends RuntimeException {

    private final ErrorCode code;

    public AnalysisException(ErrorCode code) {
        super(code.name());
        this.code = code;
    }

    public ErrorCode getCode() {
        return code;
    }
}
