package zyx.report.reportcoreservice.fill.dto;

import lombok.Data;

/**
 * 填报明细展示对象（W5 前端补全）：指标 id + 填报值。
 */
@Data
public class FillItemVO {
    private Long indicatorId;
    private String value;
}
