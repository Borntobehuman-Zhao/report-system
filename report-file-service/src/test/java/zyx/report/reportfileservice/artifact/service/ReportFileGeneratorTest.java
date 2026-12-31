package zyx.report.reportfileservice.artifact.service;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.util.DigestUtils;
import zyx.report.common.exception.BizException;
import zyx.report.reportfileservice.artifact.dto.ReportItem;
import zyx.report.reportfileservice.artifact.enums.FileErrorCode;
import zyx.report.reportfileservice.artifact.dto.ReportPayload;
import zyx.report.reportfileservice.artifact.generator.XmlBuilder;
import zyx.report.reportfileservice.artifact.generator.ZipBuilder;
import zyx.report.reportfileservice.artifact.storage.FileStorage;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

class ReportFileGeneratorTest {

    private static final String BATCH_NO = "RPT_2_20261231";
    private static final String OBJECT_KEY = "report-file/" + BATCH_NO + "/" + BATCH_NO + ".zip";

    private final FileStorage fileStorage = mock(FileStorage.class);
    private final FileArtifactService fileArtifactService = mock(FileArtifactService.class);
    private final ReportFileGenerator generator = new ReportFileGenerator(
        new XmlBuilder(), new ZipBuilder(), fileStorage, fileArtifactService);

    private ReportPayload payload() {
        ReportItem item = new ReportItem();
        item.setCode("0101");
        item.setValue("1200.00");
        ReportPayload payload = new ReportPayload();
        payload.setTaskName("2026年四季度国资上报");
        payload.setCompanyName("示例企业");
        payload.setPeriod("2026Q4");
        payload.setItems(List.of(item));
        return payload;
    }

    @Test
    @DisplayName("成功路径：生成 zip 上传到固定 key，再按 size/md5 回写成功")
    void generateSuccess() throws Exception {
        when(fileStorage.upload(eq(OBJECT_KEY), any(byte[].class), eq("application/zip"))).thenReturn(OBJECT_KEY);
        when(fileArtifactService.markSuccess(eq(BATCH_NO), eq(OBJECT_KEY), eq(BATCH_NO + ".zip"), anyLong(), anyString()))
            .thenReturn(true);

        generator.generate(BATCH_NO, payload());

        ArgumentCaptor<byte[]> bytesCaptor = ArgumentCaptor.forClass(byte[].class);
        verify(fileStorage).upload(eq(OBJECT_KEY), bytesCaptor.capture(), eq("application/zip"));
        byte[] zipBytes = bytesCaptor.getValue();
        String md5 = DigestUtils.md5DigestAsHex(zipBytes);
        verify(fileArtifactService).markSuccess(BATCH_NO, OBJECT_KEY, BATCH_NO + ".zip", zipBytes.length, md5);
        verify(fileArtifactService, never()).markFailed(anyString(), anyString());

        // 解压确认上传的 zip 内就是 XML，且指标值正确
        try (ZipInputStream zip = new ZipInputStream(new ByteArrayInputStream(zipBytes), StandardCharsets.UTF_8)) {
            ZipEntry entry = zip.getNextEntry();
            assertEquals(BATCH_NO + ".xml", entry.getName());
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            zip.transferTo(out);
            String xml = out.toString(StandardCharsets.UTF_8);
            assertTrue(xml.contains("<IND_0101>1200.00</IND_0101>"));
            assertTrue(xml.contains("2026年四季度国资上报"));
        }
    }

    @Test
    @DisplayName("上传失败：标记 markFailed 并重抛异常，不调用 markSuccess")
    void uploadFailureMarksFailedAndRethrows() {
        when(fileStorage.upload(eq(OBJECT_KEY), any(byte[].class), eq("application/zip")))
            .thenThrow(new IllegalStateException("上传 MinIO 失败"));

        BizException ex = assertThrows(BizException.class, () -> generator.generate(BATCH_NO, payload()));

        assertSame(FileErrorCode.FILE_GENERATE_FAILED, ex.getErrorCode());
        assertTrue(ex.getMessage().contains(BATCH_NO));
        assertTrue(ex.getCause() instanceof IllegalStateException);
        verify(fileArtifactService).markFailed(BATCH_NO, "上传 MinIO 失败");
        verify(fileArtifactService, never()).markSuccess(anyString(), anyString(), anyString(), anyLong(), anyString());
    }

    @Test
    @DisplayName("markFailed 自身抛异常：记录日志但仍重抛原始异常")
    void markFailedExceptionDoesNotHideOriginal() {
        when(fileStorage.upload(eq(OBJECT_KEY), any(byte[].class), eq("application/zip")))
            .thenThrow(new IllegalStateException("上传 MinIO 失败"));
        doThrow(new RuntimeException("DB down")).when(fileArtifactService).markFailed(anyString(), anyString());

        BizException ex = assertThrows(BizException.class, () -> generator.generate(BATCH_NO, payload()));

        assertSame(FileErrorCode.FILE_GENERATE_FAILED, ex.getErrorCode());
        assertTrue(ex.getCause() instanceof IllegalStateException);
        assertEquals("上传 MinIO 失败", ex.getCause().getMessage());
    }

    @Test
    @DisplayName("markSuccess 返回 false（记录被接管/已终态）：只打 warn 不抛异常")
    void markSuccessMissDoesNotThrow() {
        when(fileStorage.upload(eq(OBJECT_KEY), any(byte[].class), eq("application/zip"))).thenReturn(OBJECT_KEY);
        when(fileArtifactService.markSuccess(anyString(), anyString(), anyString(), anyLong(), anyString())).thenReturn(false);

        assertDoesNotThrow(() -> generator.generate(BATCH_NO, payload()));
        verify(fileArtifactService, never()).markFailed(anyString(), anyString());
    }

    @Test
    @DisplayName("batchNo 为空：直接抛 IllegalArgumentException，不触碰存储和数据库")
    void blankBatchNo() {
        assertThrows(IllegalArgumentException.class, () -> generator.generate(" ", payload()));
        verifyNoInteractions(fileStorage, fileArtifactService);
    }

    @Test
    @DisplayName("payload 非法（XmlBuilder 抛异常）：也走 markFailed 并重抛")
    void invalidPayloadMarksFailed() {
        when(fileArtifactService.markFailed(eq(BATCH_NO), anyString())).thenReturn(true);

        BizException ex = assertThrows(BizException.class, () -> generator.generate(BATCH_NO, null));

        assertSame(FileErrorCode.FILE_GENERATE_FAILED, ex.getErrorCode());
        assertTrue(ex.getCause() instanceof IllegalArgumentException);
        verify(fileArtifactService).markFailed(eq(BATCH_NO), anyString());
        verifyNoInteractions(fileStorage);
    }
}
