package cn.mockround.common;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.http.*;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MaxUploadSizeExceededException;
import org.springframework.web.context.request.async.AsyncRequestNotUsableException;
import org.springframework.web.servlet.resource.NoResourceFoundException;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;
import org.springframework.web.bind.MissingServletRequestParameterException;

@RestControllerAdvice
public class Errors {
    private static final Logger log = LoggerFactory.getLogger(Errors.class);

    record Failure(String message) {}

    @ExceptionHandler
    ResponseEntity<Failure> known(ApiException e) {
        return ResponseEntity.status(e.status).body(new Failure(e.getMessage()));
    }

    @ExceptionHandler
    ResponseEntity<Failure> validation(MethodArgumentNotValidException e) {
        var field = e.getBindingResult().getFieldError();
        return ResponseEntity.badRequest().body(new Failure(field == null ? "请检查输入内容" : field.getDefaultMessage()));
    }

    @ExceptionHandler({HttpMessageNotReadableException.class, MethodArgumentTypeMismatchException.class,
            MissingServletRequestParameterException.class, org.springframework.web.multipart.support.MissingServletRequestPartException.class})
    ResponseEntity<Failure> malformed() {
        return known(ApiException.bad("请求参数缺失或格式不正确"));
    }

    @ExceptionHandler
    ResponseEntity<Failure> duplicate(DuplicateKeyException e) {
        return known(ApiException.conflict("该记录已存在，请检查后重试"));
    }

    @ExceptionHandler
    ResponseEntity<Failure> tooLarge(MaxUploadSizeExceededException e) {
        return ResponseEntity.status(413).body(new Failure("文件不能超过 8 MB"));
    }

    @ExceptionHandler
    ResponseEntity<Failure> missing(NoResourceFoundException e) {
        return known(ApiException.missing());
    }

    @ExceptionHandler
    void disconnected(AsyncRequestNotUsableException e) {
        // A cancelled download (e.g. stopped speech playback) no longer accepts a JSON response.
        log.debug("Response stream closed by client");
    }

    @ExceptionHandler
    ResponseEntity<Failure> unexpected(Exception e) {
        // Do not log request bodies, SQL parameters, provider errors or personal content.
        var location = java.util.Arrays.stream(e.getStackTrace())
                .filter(frame -> frame.getClassName().startsWith("cn.mockround.")).findFirst().orElse(null);
        log.error("Request failed: {} at {}", e.getClass().getSimpleName(), location);
        return ResponseEntity.internalServerError().body(new Failure("暂时无法完成操作，请稍后重试"));
    }
}
