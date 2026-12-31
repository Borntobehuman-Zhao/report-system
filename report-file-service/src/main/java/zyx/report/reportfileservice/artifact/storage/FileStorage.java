package zyx.report.reportfileservice.artifact.storage;

/**
 * 对象存储抽象：屏蔽底层实现（MinIO / OSS / 本地磁盘），
 * 上层 ReportFileGenerator 只依赖这个接口，方便测试时 mock，也方便以后换存储实现。
 */
public interface FileStorage {

    /**
     * 上传字节内容到指定 objectKey。
     *
     * @param objectKey   对象键（如 report-file/{batchNo}/{batchNo}.zip）；同一批次重试使用相同 key 覆盖，天然幂等
     * @param content     文件内容（当前为 zip 字节数组）
     * @param contentType MIME 类型（zip 用 application/zip）
     * @return 实际存储的 objectKey，供回写 file_artifact.object_key
     */
    String upload(String objectKey, byte[] content, String contentType);
}
