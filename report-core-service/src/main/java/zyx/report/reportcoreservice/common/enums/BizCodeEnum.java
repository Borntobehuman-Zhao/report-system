package zyx.report.reportcoreservice.common.enums;

import lombok.Getter;
import zyx.report.common.enums.ErrorCode;


/**
 * 业务码：6 位数字，前 3 位代表服务，后 3 位代表具体错误
 * 110 指标服务 / 120 任务服务 / 130 填报服务 / 140 上报服务 / 500 系统
 */
@Getter
public enum BizCodeEnum implements ErrorCode {

    SUCCESS(0, "成功"),

    PARAM_ERROR(400000, "参数错误"),

    // 100 用户/认证
    LOGIN_FAILED(100001, "账号或密码错误"),
    USER_DISABLED(100002, "账号已停用，请联系管理员"),
    USERNAME_REPEAT(100003, "账号已存在"),
    USER_NOT_FOUND(100004, "用户不存在"),
    UNAUTHORIZED(100401, "未登录或登录已过期"),
    FORBIDDEN(100403, "当前角色无权限访问"),

    INDICATOR_NOT_FOUND(110001, "指标不存在"),
    INDICATOR_CODE_REPEAT(110002, "同级下指标编码重复"),

    REPORT_NOT_FOUND(120001, "报表不存在"),
    TASK_NOT_FOUND(120002, "上报任务不存在"),
    TASK_CODE_REPEAT(120003, "任务编码已存在"),
    PLAN_NOT_FOUND(120004, "报送计划不存在"),
    PLAN_TASK_EXISTS(120005, "该周期任务已生成，请到任务管理查看"),

    FILL_DATA_NOT_FOUND(130001, "填报记录不存在"),
    STATUS_TRANSITION_DENIED(130002, "非法的状态迁移"),
    APPROVAL_TASK_NOT_FOUND(130003, "待办任务不存在"),
    PROCESS_NOT_STARTED(130004, "流程尚未启动"),
    PROCESS_BUSINESS_KEY_INVALID(130005, "流程业务主键无效"),

    REPORT_RECORD_NOT_FOUND(140001, "上报批次不存在"),
    REPORT_SUBMIT_PROCESSING(140002, "正在上报，请稍后查询"),
    REPORT_SUBMIT_FAILED(140003, "上次上报失败，请重新发起"),

    INTERNAL_SERVER_ERROR(500000, "系统繁忙，请稍后重试");


    private final Integer code;
    private final String message;

    BizCodeEnum(Integer code, String message) {
        this.code = code;
        this.message = message;
    }
}
