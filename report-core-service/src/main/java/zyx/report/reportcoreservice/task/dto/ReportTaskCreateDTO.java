package zyx.report.reportcoreservice.task.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import lombok.Data;

import java.time.LocalDateTime;
import java.util.List;

/**
 * 创建上报任务入参（任务编码、名称、周期、截止时间等）。
 */
@Data
public class ReportTaskCreateDTO {

    @NotBlank(message = "任务编码不能为空")
    @Size(max = 64, message = "任务编码不能超过64字符")
    private String taskCode;

    @NotBlank(message = "任务名称不能为空")
    @Size(max = 128, message = "任务名称不能超过128字符")
    private String taskName;

    @NotBlank(message = "所属周期不能为空")
    private String period;

    private String triggerType;

    private String cronExpr;

    @NotNull(message = "截止时间不能为空")
    private LocalDateTime deadline;

    /**
     * 本次任务下发的填报表 ID 列表（必填，至少一张）；
     * 发布时按这里勾选的报表派生填报任务与填报数据
     */
    @NotEmpty(message = "请至少选择一张填报表")
    private List<Long> reportIds;
}
