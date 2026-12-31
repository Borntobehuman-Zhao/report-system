package zyx.report.common.enums;

import lombok.Getter;

/**
 * 全系统通用错误码（各服务专属业务码放各自枚举里，实现 ErrorCode 即可）。
 */
@Getter
public enum CommonErrorCode implements ErrorCode {

    SUCCESS(0, "成功"),
    PARAM_ERROR(400000, "参数错误"),
    NOT_FOUND(404000, "接口不存在"),
    METHOD_NOT_ALLOWED(405000, "不支持的请求方法"),
    SYSTEM_ERROR(500000, "系统繁忙，请稍后重试");

    private final Integer code;
    private final String message;

    CommonErrorCode(Integer code, String message) {
        this.code = code;
        this.message = message;
    }
}
