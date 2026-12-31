package zyx.report.reportcoreservice.fill.dto;

import lombok.Data;

import java.time.LocalDateTime;
import java.util.List;

/**
 * 填报数据详情（W5 前端补全）：主表信息 + 已有明细，供填报页回填输入框。
 */
@Data
public class FillDetailVO {
    private Long id;
    private Long reportId;
    private String reportName;
    private Integer bizStatus;
    private LocalDateTime submitTime;
    /** 已填报的明细；待填报时为 0 条 */
    private List<FillItemVO> items;
}
