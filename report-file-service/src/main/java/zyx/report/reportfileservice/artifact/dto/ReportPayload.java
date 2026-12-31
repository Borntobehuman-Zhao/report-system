package zyx.report.reportfileservice.artifact.dto;

import lombok.Data;

import java.util.List;

/**
 * 生成报表文件所需的上报数据契约（D6 由 core 的 /internal/fill-data/{id}/payload 返回）
 * batchNo 由消息单独传入，不放在这里。
 */
@Data
public class ReportPayload {
    private String taskName;
    private String companyName;
    private String period;
    private List<ReportItem> items;
}
