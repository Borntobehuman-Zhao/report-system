package zyx.report.reportcoreservice.task.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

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
