package zyx.report.reportcoreservice.report.dto;

import lombok.Data;

import java.util.List;

/**
 * 内部接口 /internal/fill-data/{id}/payload 返回的上报数据契约：
 * {taskName, companyName, period, items:[{code, value}]}，供 file-service 生成 XML/Zip。
 */
@Data
public class ReportPayloadVO {
    /** 上报任务名称 */
    private String taskName;
    /** 企业名称（单填报主体项目固定示例企业，后续可接组织表） */
    private String companyName;
    /** 上报周期，如 2026Q4 */
    private String period;
    /** 指标明细列表 */
    private List<ReportItemVO> items;
}
