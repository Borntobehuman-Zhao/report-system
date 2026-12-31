package zyx.report.reportcoreservice.auth.enums;

import lombok.Getter;

import java.util.Arrays;

/**
 * 系统角色（单账号单角色，够用且简单）：
 * ADMIN 管理员：任务/指标/用户管理，可查看全部业务页面
 * APPROVER 审批员：待办审批
 * FILLER 填报员：填报与上报
 */
@Getter
public enum RoleEnum {
    ADMIN("管理员"),
    APPROVER("审批员"),
    FILLER("填报员");

    private final String desc;

    RoleEnum(String desc) {
        this.desc = desc;
    }

    public static boolean isValid(String code) {
        return code != null && Arrays.stream(values()).anyMatch(r -> r.name().equals(code));
    }

    public static String descOf(String code) {
        return Arrays.stream(values())
            .filter(r -> r.name().equals(code))
            .map(RoleEnum::getDesc)
            .findFirst()
            .orElse(code);
    }
}
