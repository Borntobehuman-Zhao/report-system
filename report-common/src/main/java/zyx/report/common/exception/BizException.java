package zyx.report.common.exception;

import lombok.Getter;
import zyx.report.common.enums.ErrorCode;

/**
 * 业务异常：可预期失败（校验不通过、状态不对、资源不存在等）。
 * 接口层只返回 errorCode 的标准文案，detail 进日志用于排查；支持保留 cause 包装底层异常。
 */
@Getter
public class BizException extends RuntimeException {

    private final ErrorCode errorCode;

    public BizException(ErrorCode errorCode) {
        super(errorCode.getMessage());
        this.errorCode = errorCode;
    }

    /**
     * 带排查细节：接口只返回枚举里的文案，细节进日志
     */
    public BizException(ErrorCode errorCode, String detail) {
        super(detail == null || detail.isBlank() ? errorCode.getMessage() : detail);
        this.errorCode = errorCode;
    }

    public BizException(ErrorCode errorCode, String detail, Throwable cause) {
        super(detail == null || detail.isBlank() ? errorCode.getMessage() : detail, cause);
        this.errorCode = errorCode;
    }
}
