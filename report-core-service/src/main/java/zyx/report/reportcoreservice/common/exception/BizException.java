package zyx.report.reportcoreservice.common.exception;


import lombok.Getter;
import zyx.report.reportcoreservice.common.result.BizCodeEnum;

@Getter
public class BizException extends RuntimeException {

    private final Integer code;
    private final String message;

    public BizException(BizCodeEnum bizCodeEnum) {
        super(bizCodeEnum.getMessage());
        this.code = bizCodeEnum.getCode();
        this.message = bizCodeEnum.getMessage();
    }

    /**
     * 带排查细节：接口只返回枚举里的文案，细节进日志
     */
    public BizException(BizCodeEnum bizCodeEnum, String detail) {
        super(detail);
        this.code = bizCodeEnum.getCode();
        this.message = bizCodeEnum.getMessage();
    }
}
