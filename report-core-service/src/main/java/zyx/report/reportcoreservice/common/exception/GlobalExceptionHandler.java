package zyx.report.reportcoreservice.common.exception;


import lombok.extern.slf4j.Slf4j;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.validation.BindException;
import org.springframework.web.HttpRequestMethodNotSupportedException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.MissingServletRequestParameterException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;
import org.springframework.web.servlet.resource.NoResourceFoundException;
import zyx.report.common.enums.CommonErrorCode;
import zyx.report.common.exception.BizException;
import zyx.report.common.result.JsonData;


@Slf4j
@RestControllerAdvice
public class GlobalExceptionHandler {

    /**
     * 业务异常：预期内，用 warn，不打堆栈
     */
    @ExceptionHandler(BizException.class)
    public JsonData<Void> handleBizException(BizException e) {
        log.warn("业务异常 code={} msg={} detail={}",
            e.getErrorCode().getCode(), e.getErrorCode().getMessage(), e.getMessage());
        return JsonData.buildCodeAndMsg(e.getErrorCode().getCode(), e.getErrorCode().getMessage());
    }

    /**
     * @Valid 校验失败（请求体）
     */
    @ExceptionHandler(MethodArgumentNotValidException.class)
    public JsonData<Void> handleValidException(MethodArgumentNotValidException e) {
        String message = e.getBindingResult().getFieldError() != null
            ? e.getBindingResult().getFieldError().getDefaultMessage()
            : "参数校验失败";
        log.warn("参数校验失败：{}", message);
        return JsonData.buildCodeAndMsg(CommonErrorCode.PARAM_ERROR.getCode(), message);
    }

    /**
     * 表单绑定失败
     */
    @ExceptionHandler(BindException.class)
    public JsonData<Void> handleBindException(BindException e) {
        String message = e.getBindingResult().getFieldError() != null
            ? e.getBindingResult().getFieldError().getDefaultMessage()
            : "参数绑定失败";
        log.warn("参数绑定失败：{}", message);
        return JsonData.buildCodeAndMsg(CommonErrorCode.PARAM_ERROR.getCode(), message);
    }

    /**
     * 缺少 @RequestParam
     */
    @ExceptionHandler(MissingServletRequestParameterException.class)
    public JsonData<Void> handleMissingParam(MissingServletRequestParameterException e) {
        log.warn("缺少参数：{}", e.getParameterName());
        return JsonData.buildCodeAndMsg(CommonErrorCode.PARAM_ERROR.getCode(),
            "缺少参数：" + e.getParameterName());
    }

    /**
     * 参数类型不对，如 ?reportId=abc
     */
    @ExceptionHandler(MethodArgumentTypeMismatchException.class)
    public JsonData<Void> handleTypeMismatch(MethodArgumentTypeMismatchException e) {
        log.warn("参数类型错误：{}={}", e.getName(), e.getValue());
        return JsonData.buildCodeAndMsg(CommonErrorCode.PARAM_ERROR.getCode(),
            "参数类型错误：" + e.getName());
    }

    /**
     * 路径不存在（Spring 6.1+ 抛 NoResourceFoundException）
     */
    @ExceptionHandler(NoResourceFoundException.class)
    public JsonData<Void> handleNotFound(NoResourceFoundException e) {
        log.warn("路径不存在：{}", e.getResourcePath());
        return JsonData.buildCodeAndMsg(CommonErrorCode.NOT_FOUND.getCode(), "接口不存在：" + e.getResourcePath());
    }

    /**
     * 方法不支持，如 GET 接口用 POST 访问
     */
    @ExceptionHandler(HttpRequestMethodNotSupportedException.class)
    public JsonData<Void> handleMethodNotSupported(HttpRequestMethodNotSupportedException e) {
        log.warn("方法不支持：{}", e.getMethod());
        return JsonData.buildCodeAndMsg(CommonErrorCode.METHOD_NOT_ALLOWED.getCode(), "不支持的请求方法：" + e.getMethod());
    }


    /**
     * 请求体缺失或 JSON 格式非法（客户端问题，不能落到兜底报"系统繁忙"）
     */
    @ExceptionHandler(HttpMessageNotReadableException.class)
    public JsonData<Void> handleNotReadable(HttpMessageNotReadableException e) {
        log.warn("请求体无法解析：{}", e.getMessage());
        return JsonData.buildCodeAndMsg(CommonErrorCode.PARAM_ERROR.getCode(),
            "请求体格式错误或为空");
    }

    /**
     * 兜底：非预期异常，error + 全堆栈，但不返回给前端
     */
    @ExceptionHandler(Exception.class)
    public JsonData<Void> handleException(Exception e) {
        log.error("系统异常", e);
        return JsonData.buildResult(CommonErrorCode.SYSTEM_ERROR);
    }
}
