package com.jobagent.analysis.controller;

import com.jobagent.analysis.AnalysisException;
import com.jobagent.analysis.model.ErrorCode;
import com.jobagent.analysis.model.ErrorVO;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.web.ErrorResponse;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.multipart.MaxUploadSizeExceededException;
import org.springframework.web.multipart.MultipartException;

/**
 * 把异常统一转换为接口约定的错误格式。
 *
 * @author Sean
 * @date 2026/12/28
 */
@RestControllerAdvice
public class ApiExceptionHandler {

    private static final Logger LOGGER = LoggerFactory.getLogger(ApiExceptionHandler.class);

    @ExceptionHandler
    public ResponseEntity<ErrorVO> handle(Exception e) {
        ErrorCode code = toCode(e);
        if (code == ErrorCode.INTERNAL_ERROR) {
            LOGGER.error("请求处理失败", e);
        }
        return ResponseEntity.status(code.httpStatus()).body(code.toVO());
    }

    private static ErrorCode toCode(Exception e) {
        if (e instanceof AnalysisException analysisException) {
            return analysisException.getCode();
        }
        if (e instanceof MaxUploadSizeExceededException) {
            return ErrorCode.FILE_TOO_LARGE;
        }
        // Spring 自带的 4xx 异常都实现 ErrorResponse，例如缺少字段、方法不支持；表单和 JSON 格式错误除外
        boolean clientError = e instanceof MultipartException || e instanceof HttpMessageNotReadableException
                || e instanceof ErrorResponse response && response.getStatusCode().is4xxClientError();
        return clientError ? ErrorCode.INVALID_REQUEST : ErrorCode.INTERNAL_ERROR;
    }
}
