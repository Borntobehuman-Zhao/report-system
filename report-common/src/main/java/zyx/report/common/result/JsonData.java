package zyx.report.common.result;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;
import zyx.report.common.enums.CommonErrorCode;
import zyx.report.common.enums.ErrorCode;

/**
 * 统一 HTTP 响应体：{code, msg, data}。
 */
@Data
@AllArgsConstructor
@NoArgsConstructor
public class JsonData<T> {

    private Integer code;
    private String msg;
    private T data;

    public static <T> JsonData<T> buildSuccess(T data) {
        return new JsonData<>(CommonErrorCode.SUCCESS.getCode(), CommonErrorCode.SUCCESS.getMessage(), data);
    }

    public static JsonData<Void> buildSuccess() {
        return buildSuccess(null);
    }

    public static <T> JsonData<T> buildResult(ErrorCode errorCode) {
        return new JsonData<>(errorCode.getCode(), errorCode.getMessage(), null);
    }

    public static <T> JsonData<T> buildError(String msg) {
        return new JsonData<>(CommonErrorCode.SYSTEM_ERROR.getCode(), msg, null);
    }

    public static <T> JsonData<T> buildCodeAndMsg(Integer code, String msg) {
        return new JsonData<>(code, msg, null);
    }
}
