package zyx.report.reportfileservice.artifact.storage;

import io.minio.MinioClient;
import io.minio.ObjectWriteResponse;
import io.minio.PutObjectArgs;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import zyx.report.common.exception.BizException;
import zyx.report.reportfileservice.artifact.config.MinioProperties;
import zyx.report.reportfileservice.artifact.enums.FileErrorCode;

import java.io.IOException;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class MinioFileStorageTest {

    private final MinioClient minioClient = mock(MinioClient.class);
    private final MinioProperties properties = new MinioProperties();
    private final MinioFileStorage storage = new MinioFileStorage(minioClient, properties);

    @Test
    @DisplayName("upload 成功：调用 putObject 并返回 objectKey")
    void uploadOk() throws Exception {
        properties.setBucket("report-files");
        when(minioClient.putObject(any(PutObjectArgs.class))).thenReturn(mock(ObjectWriteResponse.class));

        String key = "report-file/RPT_2_20261231/RPT_2_20261231.zip";
        String result = storage.upload(key, "zip-bytes".getBytes(), "application/zip");

        assertEquals(key, result);
        ArgumentCaptor<PutObjectArgs> captor = ArgumentCaptor.forClass(PutObjectArgs.class);
        verify(minioClient).putObject(captor.capture());
        assertEquals("report-files", captor.getValue().bucket());
        assertEquals(key, captor.getValue().object());
        assertEquals("application/zip", captor.getValue().contentType());
    }

    @Test
    @DisplayName("upload 失败：MinIO 异常包装成 BizException，保留 cause 与错误码")
    void uploadFailureWrapsException() throws Exception {
        properties.setBucket("report-files");
        IOException cause = new IOException("connect timeout");
        when(minioClient.putObject(any(PutObjectArgs.class))).thenThrow(cause);

        BizException ex = assertThrows(BizException.class,
            () -> storage.upload("k", new byte[]{1}, "application/zip"));

        assertSame(FileErrorCode.FILE_UPLOAD_FAILED, ex.getErrorCode());
        assertSame(cause, ex.getCause());
        assertEquals(true, ex.getMessage().contains("k"));
    }
}
