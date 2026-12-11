package zyx.report.reportcoreservice.task.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import lombok.Data;

import java.time.LocalDateTime;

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
}
