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

    /** 业务码：0 成功，非 0 失败（6 位错误码） */
    private Integer code;
    /** 给用户看的提示文案 */
    private String msg;
    /** 业务数据，失败时为 null */
    private T data;

    /** 成功并携带数据 */
    public static <T> JsonData<T> buildSuccess(T data) {
        return new JsonData<>(CommonErrorCode.SUCCESS.getCode(), CommonErrorCode.SUCCESS.getMessage(), data);
    }

    /** 成功且无返回数据 */
    public static JsonData<Void> buildSuccess() {
        return buildSuccess(null);
    }

    /** 按错误码枚举构建失败响应（只返回标准文案，不暴露内部细节） */
    public static <T> JsonData<T> buildResult(ErrorCode errorCode) {
        return new JsonData<>(errorCode.getCode(), errorCode.getMessage(), null);
    }

    /** 构建系统错误响应并指定文案 */
    public static <T> JsonData<T> buildError(String msg) {
        return new JsonData<>(CommonErrorCode.SYSTEM_ERROR.getCode(), msg, null);
    }

    /** 按任意 code/msg 构建响应（如参数校验失败时使用校验器返回的具体文案） */
    public static <T> JsonData<T> buildCodeAndMsg(Integer code, String msg) {
        return new JsonData<>(code, msg, null);
    }
}
