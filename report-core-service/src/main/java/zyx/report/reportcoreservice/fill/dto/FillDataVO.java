package zyx.report.reportcoreservice.fill.dto;

import lombok.Data;

import java.time.LocalDateTime;

/**
 * 填报数据列表展示对象（W5 前端补全）：
 * 在 biz_fill_data 基础上补充报表名称，供填报页/上报页选择填报记录使用。
 */
@Data
public class FillDataVO {
    /** 填报数据 id（提交填报、提交上报都用这个 id） */
    private Long id;
    /** 报表 id */
    private Long reportId;
    /** 报表名称（来自 biz_report，便于前端展示） */
    private String reportName;
    /** 所属上报任务名称（来自 biz_report_task） */
    private String taskName;
    /** 所属上报周期，如 2026Q4（来自 biz_report_task） */
    private String period;
    /** 业务状态：0待填报/1待审批/2已退回/3待上报/4上报中/5已上报/6上报失败 */
    private Integer bizStatus;
    /** 提交时间（进入待审批时写入） */
    private LocalDateTime submitTime;
    /** 最后更新时间 */
    private LocalDateTime updateTime;
}
