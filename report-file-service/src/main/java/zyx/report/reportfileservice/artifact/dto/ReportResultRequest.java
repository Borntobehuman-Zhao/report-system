package zyx.report.reportfileservice.artifact.dto;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * 回调 core 结果接口的请求体：字段名与 core 的 ReportResultDTO 对齐。
 */
@Data
@NoArgsConstructor
@AllArgsConstructor
public class ReportResultRequest {
    /** 是否成功 */
    private Boolean success;
    /** 成功时的文件地址（MinIO objectKey） */
    private String fileUrl;
    /** 失败原因 */
    private String errorMsg;

    /** 构造成功回调 */
    public static ReportResultRequest success(String fileUrl) {
        return new ReportResultRequest(Boolean.TRUE, fileUrl, null);
    }

    /** 构造失败回调 */
    public static ReportResultRequest failure(String errorMsg) {
        return new ReportResultRequest(Boolean.FALSE, null, errorMsg);
    }
}
