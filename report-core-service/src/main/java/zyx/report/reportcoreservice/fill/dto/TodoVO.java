package zyx.report.reportcoreservice.fill.dto;

import lombok.Data;

import java.time.LocalDateTime;

@Data
public class TodoVO {
    private String taskId;
    private String taskName;
    private Long fillDataId;
    private String reportName;
    private Integer bizStatus;
    private LocalDateTime submitTime;
}
