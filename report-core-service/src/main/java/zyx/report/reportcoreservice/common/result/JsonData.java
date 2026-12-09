package zyx.report.reportcoreservice.common.result;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;
import zyx.report.reportcoreservice.common.enums.BizCodeEnum;

@Data
@AllArgsConstructor
@NoArgsConstructor
public class JsonData<T> {

    private Integer code;
    private String msg;
    private T data;

    public static <T> JsonData<T> buildSuccess(T data) {
        return new JsonData<>(BizCodeEnum.SUCCESS.getCode(), BizCodeEnum.SUCCESS.getMessage(), data);
    }

    public static JsonData<Void> buildSuccess() {
        return buildSuccess(null);
    }

    public static <T> JsonData<T> buildResult(BizCodeEnum codeEnum) {
        return new JsonData<>(codeEnum.getCode(), codeEnum.getMessage(), null);
    }

    public static <T> JsonData<T> buildError(String msg) {
        return new JsonData<>(BizCodeEnum.INTERNAL_SERVER_ERROR.getCode(), msg, null);
    }

    public static <T> JsonData<T> buildCodeAndMsg(Integer code, String msg) {
        return new JsonData<>(code, msg, null);
    }
}
