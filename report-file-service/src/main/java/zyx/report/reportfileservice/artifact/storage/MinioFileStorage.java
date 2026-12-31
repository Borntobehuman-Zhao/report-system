package zyx.report.reportfileservice.artifact.storage;

import io.minio.MinioClient;
import io.minio.PutObjectArgs;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import zyx.report.common.exception.BizException;
import zyx.report.reportfileservice.artifact.config.MinioProperties;
import zyx.report.reportfileservice.artifact.enums.FileErrorCode;

import java.io.ByteArrayInputStream;

/**
 * FileStorage 的 MinIO 实现：把字节内容 putObject 到指定 bucket/objectKey。
 * <p>
 * MinIO SDK 的 putObject 声明了一堆受检异常（IOException/ErrorResponseException 等），
 * 这里统一捕获并翻译成业务异常 BizException（保留原始 cause），避免把 SDK 异常泄露给上层。
 */
@Component
@RequiredArgsConstructor
public class MinioFileStorage implements FileStorage {

    /** MinIO 客户端，由 MinioConfig 根据 Nacos 的 minio.* 配置创建 */
    private final MinioClient minioClient;
    /** MinIO 配置（当前主要用 bucket） */
    private final MinioProperties minioProperties;


    /**
     * 上传文件内容；使用 ByteArrayInputStream 一次性写入（第三参 -1 表示不分片、按长度直接上传）。
     * 失败抛 BizException(FILE_UPLOAD_FAILED)，由 ReportFileGenerator 统一 markFailed 并重抛给 MQ 重试。
     */
    @Override
    public String upload(String objectKey, byte[] content, String contentType) {
        try {
            minioClient.putObject(PutObjectArgs.builder()
                .bucket(minioProperties.getBucket())
                .object(objectKey)
                .contentType(contentType)
                .stream(new ByteArrayInputStream(content), content.length, -1)
                .build());
            return objectKey;
        } catch (Exception e) {
            // 把受检异常统一翻译成运行时业务异常，保留原始 cause 方便排查
            throw new BizException(FileErrorCode.FILE_UPLOAD_FAILED, "上传 MinIO 失败 objectKey=" + objectKey, e);
        }
    }
}
