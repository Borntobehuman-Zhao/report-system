package zyx.report.reportfileservice.artifact.enums;

import lombok.Getter;

import java.util.Arrays;

/**
 * file_artifact.status 状态：0 处理中 / 1 成功 / 2 失败
 */
@Getter
public enum FileStatus {

    PROCESSING(0, "处理中"),
    SUCCESS(1, "成功"),
    FAILED(2, "失败");

    private final int code;
    private final String desc;

    FileStatus(int code, String desc) {
        this.code = code;
        this.desc = desc;
    }

    /**
     * 按 code 查枚举。
     * 与 core 的 BizStatus.of(int) 不同：这里入参可为 null（DB 字段 nullable）、查不到也返回 null，
     * 由调用方决定是打 warn + 跳过，还是抛异常。
     */
    public static FileStatus of(Integer code) {
        if (code == null) {
            return null;
        }
        return Arrays.stream(values())
                .filter(s -> s.code == code)
                .findFirst()
                .orElse(null);
    }
}
