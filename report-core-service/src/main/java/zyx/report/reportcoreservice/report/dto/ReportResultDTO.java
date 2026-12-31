package zyx.report.reportcoreservice.report.dto;

import lombok.Data;

/**
 * file-service 回调 core 上报结果的入参：
 * success=true 时带 fileUrl（MinIO objectKey）；success=false 时带 errorMsg。
 */
@Data
public class ReportResultDTO {
    /** 是否成功；必填，true=生成上传成功，false=失败 */
    private Boolean success;
    /** 成功时的文件地址（当前为 MinIO objectKey） */
    private String fileUrl;
    /** 失败原因（超过 512 字符由 core 截断） */
    private String errorMsg;
}
