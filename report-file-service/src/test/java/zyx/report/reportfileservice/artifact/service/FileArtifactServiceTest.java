package zyx.report.reportfileservice.artifact.service;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import zyx.report.reportfileservice.artifact.mapper.FileArtifactMapper;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class FileArtifactServiceTest {

    private final FileArtifactMapper mapper = mock(FileArtifactMapper.class);
    private final FileArtifactService service = new FileArtifactService(mapper);

    @Test
    @DisplayName("markSuccess：rows=1 返回 true，参数完整传给 Mapper")
    void markSuccessOk() {
        when(mapper.markSuccess("RPT_2_20261231", "report-file/RPT_2_20261231/RPT_2_20261231.zip",
            "RPT_2_20261231.zip", 123L, "abc")).thenReturn(1);

        assertTrue(service.markSuccess("RPT_2_20261231", "report-file/RPT_2_20261231/RPT_2_20261231.zip",
            "RPT_2_20261231.zip", 123L, "abc"));
    }

    @Test
    @DisplayName("markSuccess：rows=0（被接管/已终态）返回 false")
    void markSuccessMiss() {
        when(mapper.markSuccess(anyString(), anyString(), anyString(), anyLong(), anyString())).thenReturn(0);

        assertFalse(service.markSuccess("RPT_2_20261231", "k", "f", 1L, "md5"));
    }

    @Test
    @DisplayName("markFailed：正常写 errorMsg，rows=1 返回 true")
    void markFailedOk() {
        when(mapper.markFailed("RPT_2_20261231", "上传 MinIO 失败")).thenReturn(1);

        assertTrue(service.markFailed("RPT_2_20261231", "上传 MinIO 失败"));
        verify(mapper).markFailed("RPT_2_20261231", "上传 MinIO 失败");
    }

    @Test
    @DisplayName("markFailed：errorMsg 为空/空白时兜底为“文件生成失败”")
    void markFailedBlankDefault() {
        when(mapper.markFailed(anyString(), anyString())).thenReturn(1);

        service.markFailed("B1", null);
        service.markFailed("B2", "   ");

        verify(mapper).markFailed("B1", "文件生成失败");
        verify(mapper).markFailed("B2", "文件生成失败");
    }

    @Test
    @DisplayName("markFailed：超过 512 字符截断到 512，并先 trim")
    void markFailedTruncate() {
        String longMsg = "  " + "错".repeat(600) + "  ";
        when(mapper.markFailed(eq("B1"), anyString())).thenReturn(1);

        service.markFailed("B1", longMsg);

        ArgumentCaptor<String> captor = ArgumentCaptor.forClass(String.class);
        verify(mapper).markFailed(eq("B1"), captor.capture());
        assertEquals(512, captor.getValue().length());
        assertTrue(captor.getValue().chars().allMatch(c -> c == '错'));
    }

    @Test
    @DisplayName("markFailed：rows=0 返回 false")
    void markFailedMiss() {
        when(mapper.markFailed(anyString(), anyString())).thenReturn(0);

        assertFalse(service.markFailed("B1", "boom"));
        verify(mapper, never()).markSuccess(anyString(), anyString(), anyString(), anyLong(), anyString());
    }
}
