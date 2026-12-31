package zyx.report.common.enums;

/**
 * 统一错误码接口：业务码枚举/通用错误码实现它，BizException 与 JsonData 面向接口编程。
 */
public interface ErrorCode {

    Integer getCode();

    String getMessage();
}
