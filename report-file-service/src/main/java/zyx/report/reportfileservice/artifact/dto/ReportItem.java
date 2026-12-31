package zyx.report.reportfileservice.artifact.dto;

import lombok.Data;

/**
 * 单个指标项：code 为指标编码（如 0101），value 为填报值。
 */
@Data
public class ReportItem {
    private String code;
    private String value;
}
