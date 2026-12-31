package zyx.report.reportcoreservice.fill.dto;

import lombok.Data;

import java.time.LocalDateTime;

/**
 * 审批待办列表返回对象（填报数据、报表、任务等展示字段）。
 */
@Data
public class TodoVO {
    private String taskId;
    private String taskName;
    private Long fillDataId;
    private String reportName;
    private Integer bizStatus;
    private LocalDateTime submitTime;
}
