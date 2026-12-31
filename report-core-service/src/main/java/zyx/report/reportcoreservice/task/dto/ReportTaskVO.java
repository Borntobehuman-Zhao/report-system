package zyx.report.reportcoreservice.task.dto;

import lombok.Data;

import java.time.LocalDateTime;
import java.util.List;

/**
 * 上报任务展示对象（列表/详情共用）：
 * 在 biz_report_task 基础上补充任务勾选的填报表 ID 与名称，供前端展示“包含报表”。
 */
@Data
public class ReportTaskVO {
    private Long id;
    private String taskCode;
    private String taskName;
    private String period;
    private String triggerType;
    private String cronExpr;
    private LocalDateTime deadline;
    private Integer status;
    private LocalDateTime createTime;
    private LocalDateTime updateTime;
    /** 任务勾选的填报表 ID 列表 */
    private List<Long> reportIds;
    /** 任务勾选的填报表名称列表（与 reportIds 顺序对应） */
    private List<String> reportNames;
}
