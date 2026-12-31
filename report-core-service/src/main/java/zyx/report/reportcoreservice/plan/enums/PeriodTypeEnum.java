package zyx.report.reportcoreservice.plan.enums;

import lombok.Getter;

import java.util.Arrays;

/**
 * 报送计划的周期类型：决定自动生成任务时 period 的格式与截止时间。
 * MONTH → 202701（年月）/ QUARTER → 2027Q1 / YEAR → 2027
 */
@Getter
public enum PeriodTypeEnum {
    MONTH("月度"),
    QUARTER("季度"),
    YEAR("年度");

    private final String desc;

    PeriodTypeEnum(String desc) {
        this.desc = desc;
    }

    public static boolean isValid(String code) {
        return code != null && Arrays.stream(values()).anyMatch(t -> t.name().equals(code));
    }

    public static String descOf(String code) {
        return Arrays.stream(values())
            .filter(t -> t.name().equals(code))
            .map(PeriodTypeEnum::getDesc)
            .findFirst()
            .orElse(code);
    }
}
