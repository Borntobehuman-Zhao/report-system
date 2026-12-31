package zyx.report.reportfileservice.artifact.storage;

import io.minio.MinioClient;
import io.minio.PutObjectArgs;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import zyx.report.common.exception.BizException;
import zyx.report.reportfileservice.artifact.config.MinioProperties;
import zyx.report.reportfileservice.artifact.enums.FileErrorCode;

import java.io.ByteArrayInputStream;

@Component
@RequiredArgsConstructor
public class MinioFileStorage implements FileStorage {

    private final MinioClient minioClient;
    private final MinioProperties minioProperties;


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
            // 把受检异常统一翻译成运行时异常，保留原始 cause 方便排查
            throw new BizException(FileErrorCode.FILE_UPLOAD_FAILED, "上传 MinIO 失败 objectKey=" + objectKey, e);
        }
    }
}
