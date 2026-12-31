package zyx.report.reportcoreservice.plan.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.Size;
import lombok.Data;

import java.util.List;

/**
 * 新建报送计划入参（任务模板）：周期类型 + cron + 勾选的填报表 + 是否自动发布。
 */
@Data
public class PlanCreateDTO {

    @NotBlank(message = "计划名称不能为空")
    @Size(max = 128, message = "计划名称不能超过128字符")
    private String planName;

    /** MONTH / QUARTER / YEAR */
    @NotBlank(message = "周期类型不能为空")
    private String periodType;

    /** Spring 6 段 cron，如 0 0 9 1 * * */
    @NotBlank(message = "执行计划不能为空")
    @Size(max = 64, message = "执行计划不能超过64字符")
    private String cronExpr;

    /** 生成后是否自动发布：1自动发布 0只生成草稿，默认 1 */
    private Integer autoPublish;

    @NotEmpty(message = "请至少选择一张填报表")
    private List<Long> reportIds;
}
