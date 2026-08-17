package com.zcx.common.web;

import com.zcx.common.api.ErrorResponse;
import com.zcx.common.exception.ApiException;
import java.util.List;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataAccessException;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.MissingPathVariableException;
import org.springframework.web.bind.MissingRequestHeaderException;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.bind.support.WebExchangeBindException;
import org.springframework.web.method.annotation.HandlerMethodValidationException;

/** 统一协议错误边界，保持中性消息并隔离基础设施细节。 */
@RestControllerAdvice
public class GlobalExceptionHandler {

    private static final Logger LOGGER = LoggerFactory.getLogger(GlobalExceptionHandler.class);

    @ExceptionHandler(ApiException.class)
    public ResponseEntity<ErrorResponse> handleApiException(ApiException exception) {
        return response(exception.getStatus(), exception.getCode(), exception.getMessage(), List.of());
    }

    @ExceptionHandler(MethodArgumentNotValidException.class)
    public ResponseEntity<ErrorResponse> handleValidation(MethodArgumentNotValidException exception) {
        List<ErrorResponse.FieldErrorView> fields = exception.getBindingResult().getFieldErrors().stream()
                .map(error -> new ErrorResponse.FieldErrorView(error.getField(),
                        error.getCode() == null ? "INVALID" : error.getCode()))
                .toList();
        return response(HttpStatus.BAD_REQUEST, "VALIDATION_FAILED", "请求参数无效。", fields);
    }

    @ExceptionHandler({HandlerMethodValidationException.class, WebExchangeBindException.class,
            HttpMessageNotReadableException.class, MissingPathVariableException.class,
            MissingRequestHeaderException.class, MethodArgumentTypeMismatchException.class})
    public ResponseEntity<ErrorResponse> handleRequestValidation(Exception exception) {
        return response(HttpStatus.BAD_REQUEST, "VALIDATION_FAILED", "请求参数无效。", List.of());
    }

    @ExceptionHandler(DataIntegrityViolationException.class)
    public ResponseEntity<ErrorResponse> handleConstraint(DataIntegrityViolationException exception) {
        return response(HttpStatus.CONFLICT, "CONFLICT", "操作冲突，请重新读取后重试。", List.of());
    }

    @ExceptionHandler(DataAccessException.class)
    public ResponseEntity<ErrorResponse> handleDataAccess(DataAccessException exception) {
        LOGGER.warn("Slice 0 数据依赖不可用，requestId={}", RequestIdContext.current());
        return response(HttpStatus.SERVICE_UNAVAILABLE, "DEPENDENCY_UNAVAILABLE", "依赖服务暂不可用。", List.of());
    }

    @ExceptionHandler(Exception.class)
    public ResponseEntity<ErrorResponse> handleUnexpected(Exception exception) {
        LOGGER.error("Slice 0 未处理异常，requestId={}", RequestIdContext.current(), exception);
        return response(HttpStatus.INTERNAL_SERVER_ERROR, "INTERNAL_ERROR", "系统暂不可用。", List.of());
    }

    private ResponseEntity<ErrorResponse> response(HttpStatus status,
                                                   String code,
                                                   String message,
                                                   List<ErrorResponse.FieldErrorView> fieldErrors) {
        return ResponseEntity.status(status)
                .body(new ErrorResponse(code, message, RequestIdContext.current(), fieldErrors));
    }
}
