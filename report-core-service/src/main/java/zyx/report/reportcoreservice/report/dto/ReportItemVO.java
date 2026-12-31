package zyx.report.reportcoreservice.report.dto;

import lombok.Data;

/**
 * 内部接口返回给 file-service 的单个指标项：code=指标编码，value=填报值。
 */
@Data
public class ReportItemVO {
    private String code;
    private String value;
}
