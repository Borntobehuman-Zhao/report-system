package zyx.report.reportcoreservice.common.enums;

import lombok.Getter;

import java.util.Arrays;

/**
 * 填报数据业务状态枚举（0待填报/1待审批/2已退回/3待上报/4上报中/5已上报/6上报失败）。
 */
@Getter
public enum BizStatus {
    WAIT_FILL(0, "待填报"),
    WAIT_APPROVE(1, "待审批"),
    RETURNED(2, "已退回"),
    WAIT_REPORT(3, "待上报"),
    REPORTING(4, "上报中"),
    REPORTED(5, "已上报"),
    REPORT_FAILED(6, "上报失败");
    private final int code;
    private final String desc;

    BizStatus(int code, String desc) {
        this.code = code;
        this.desc = desc;
    }

    public static BizStatus of(int code) {
        return Arrays.stream(values())
                .filter(s -> s.code == code)
                .findFirst()
                .orElseThrow(() -> new IllegalArgumentException("未知业务状态" + code));
    }
}
