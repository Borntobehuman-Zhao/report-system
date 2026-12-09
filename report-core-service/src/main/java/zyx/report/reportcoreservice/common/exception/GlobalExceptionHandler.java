package zyx.report.reportcoreservice.common.exception;


import lombok.extern.slf4j.Slf4j;
import org.springframework.validation.BindException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.MissingServletRequestParameterException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;
import zyx.report.reportcoreservice.common.result.BizCodeEnum;
import zyx.report.reportcoreservice.common.result.JsonData;


@Slf4j
@RestControllerAdvice
public class GlobalExceptionHandler {

    /**
     * 业务异常：预期内，用 warn，不打堆栈
     */
    @ExceptionHandler(BizException.class)
    public JsonData<Void> handleBizException(BizException e) {
        log.warn("业务异常 code={} detail={}", e.getCode(), e.getMessage());
        return JsonData.buildCodeAndMsg(e.getCode(), e.getMessage());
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
        return JsonData.buildCodeAndMsg(BizCodeEnum.PARAM_ERROR.getCode(), message);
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
        return JsonData.buildCodeAndMsg(BizCodeEnum.PARAM_ERROR.getCode(), message);
    }

    /**
     * 缺少 @RequestParam
     */
    @ExceptionHandler(MissingServletRequestParameterException.class)
    public JsonData<Void> handleMissingParam(MissingServletRequestParameterException e) {
        log.warn("缺少参数：{}", e.getParameterName());
        return JsonData.buildCodeAndMsg(BizCodeEnum.PARAM_ERROR.getCode(),
            "缺少参数：" + e.getParameterName());
    }

    /**
     * 参数类型不对，如 ?reportId=abc
     */
    @ExceptionHandler(MethodArgumentTypeMismatchException.class)
    public JsonData<Void> handleTypeMismatch(MethodArgumentTypeMismatchException e) {
        log.warn("参数类型错误：{}={}", e.getName(), e.getValue());
        return JsonData.buildCodeAndMsg(BizCodeEnum.PARAM_ERROR.getCode(),
            "参数类型错误：" + e.getName());
    }

    /**
     * 兜底：非预期异常，error + 全堆栈，但不返回给前端
     */
    @ExceptionHandler(Exception.class)
    public JsonData<Void> handleException(Exception e) {
        log.error("系统异常", e);
        return JsonData.buildResult(BizCodeEnum.INTERNAL_SERVER_ERROR);
    }
}
