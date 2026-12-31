package zyx.report.reportfileservice.artifact.enums;

import lombok.Getter;
import zyx.report.common.enums.ErrorCode;

/**
 * file-service 业务错误码：150 开头（与 core 的 110/120/130/140 区分）。
 */
@Getter
public enum FileErrorCode implements ErrorCode {

    FILE_GENERATE_FAILED(150001, "文件生成失败"),
    FILE_UPLOAD_FAILED(150002, "文件上传失败");

    private final Integer code;
    private final String message;

    FileErrorCode(Integer code, String message) {
        this.code = code;
        this.message = message;
    }
}
