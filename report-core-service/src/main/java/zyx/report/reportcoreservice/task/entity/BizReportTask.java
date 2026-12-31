package zyx.report.reportcoreservice.task.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

/**
 * biz_report_task 上报任务实体：一次上报活动（任务编码、周期、状态）。
 */
@Data
@TableName("biz_report_task")
public class BizReportTask {
    @TableId(type = IdType.AUTO)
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
}
