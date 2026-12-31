package zyx.report.reportfileservice.artifact.service;

import com.baomidou.mybatisplus.core.MybatisConfiguration;
import com.baomidou.mybatisplus.core.metadata.TableInfoHelper;
import org.apache.ibatis.builder.MapperBuilderAssistant;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import zyx.report.common.exception.BizException;
import zyx.report.common.result.JsonData;
import zyx.report.reportfileservice.artifact.client.CoreReportClient;
import zyx.report.reportfileservice.artifact.dto.ReportPayload;
import zyx.report.reportfileservice.artifact.dto.ReportResultRequest;
import zyx.report.reportfileservice.artifact.entity.FileArtifact;
import zyx.report.reportfileservice.artifact.enums.FileErrorCode;
import zyx.report.reportfileservice.artifact.mapper.FileArtifactMapper;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * ReportFileProcessor 单测：覆盖 Feign 回查/回调的成功与失败、回调失败重试语义。
 */
class ReportFileProcessorTest {

    private static final String BATCH_NO = "RPT_2_20261231";
    private static final String OBJECT_KEY = "report-file/" + BATCH_NO + "/" + BATCH_NO + ".zip";

    private final CoreReportClient coreClient = mock(CoreReportClient.class);
    private final ReportFileGenerator generator = mock(ReportFileGenerator.class);
    private final FileArtifactService artifactService = mock(FileArtifactService.class);
    private final FileArtifactMapper artifactMapper = mock(FileArtifactMapper.class);
    private final ReportFileProcessor processor = new ReportFileProcessor(coreClient, generator, artifactService, artifactMapper);

    /** 纯 Mockito 单测需要手动初始化 MP 实体元数据，LambdaQueryWrapper 才能解析列名 */
    @BeforeAll
    static void initTableInfo() {
        TableInfoHelper.initTableInfo(new MapperBuilderAssistant(new MybatisConfiguration(), ""), FileArtifact.class);
    }

    private ReportPayload payload() {
        ReportPayload p = new ReportPayload();
        p.setTaskName("2026年四季度国资上报");
        p.setPeriod("2026Q4");
        return p;
    }

    private FileArtifact artifact(int status, String objectKey) {
        FileArtifact a = new FileArtifact();
        a.setBatchNo(BATCH_NO);
        a.setStatus(status);
        a.setObjectKey(objectKey);
        return a;
    }

    @Test
    @DisplayName("成功链路：回查 payload → 生成上传 → 用 objectKey 回调 core 成功")
    void processSuccess() {
        when(coreClient.getPayload(2L)).thenReturn(JsonData.buildSuccess(payload()));
        when(artifactMapper.selectOne(any())).thenReturn(artifact(1, OBJECT_KEY));
        when(coreClient.reportResult(eq(BATCH_NO), any(ReportResultRequest.class))).thenReturn(JsonData.buildSuccess());

        processor.process(BATCH_NO, 2L);

        verify(generator).generate(eq(BATCH_NO), any(ReportPayload.class));
        ArgumentCaptor<ReportResultRequest> captor = ArgumentCaptor.forClass(ReportResultRequest.class);
        verify(coreClient).reportResult(eq(BATCH_NO), captor.capture());
        assertEquals(Boolean.TRUE, captor.getValue().getSuccess());
        assertEquals(OBJECT_KEY, captor.getValue().getFileUrl());
        verify(artifactService, never()).markFailed(anyString(), anyString());
    }

    @Test
    @DisplayName("回查 payload 失败：markFailed + 通知 core 失败 + 抛 PAYLOAD_QUERY_FAILED")
    void fetchPayloadFailure() {
        when(coreClient.getPayload(2L)).thenReturn(JsonData.buildCodeAndMsg(130001, "填报数据不存在"));
        when(artifactService.markFailed(eq(BATCH_NO), anyString())).thenReturn(true);
        when(coreClient.reportResult(eq(BATCH_NO), any(ReportResultRequest.class))).thenReturn(JsonData.buildSuccess());

        BizException ex = assertThrows(BizException.class, () -> processor.process(BATCH_NO, 2L));

        assertEquals(FileErrorCode.PAYLOAD_QUERY_FAILED, ex.getErrorCode());
        verify(artifactService).markFailed(eq(BATCH_NO), anyString());
        verify(generator, never()).generate(anyString(), any());
        ArgumentCaptor<ReportResultRequest> captor = ArgumentCaptor.forClass(ReportResultRequest.class);
        verify(coreClient).reportResult(eq(BATCH_NO), captor.capture());
        assertEquals(Boolean.FALSE, captor.getValue().getSuccess());
        assertTrue(captor.getValue().getErrorMsg().contains("回查 payload 失败"));
    }

    @Test
    @DisplayName("生成失败：通知 core 失败（取根因文案）后重抛原异常")
    void generateFailureNotifiesCore() {
        when(coreClient.getPayload(2L)).thenReturn(JsonData.buildSuccess(payload()));
        when(coreClient.reportResult(eq(BATCH_NO), any(ReportResultRequest.class))).thenReturn(JsonData.buildSuccess());
        doThrow(new BizException(FileErrorCode.FILE_GENERATE_FAILED, "文件生成失败 batchNo=" + BATCH_NO,
            new IllegalStateException("上传 MinIO 失败 objectKey=" + OBJECT_KEY)))
            .when(generator).generate(eq(BATCH_NO), any(ReportPayload.class));

        BizException ex = assertThrows(BizException.class, () -> processor.process(BATCH_NO, 2L));

        assertEquals(FileErrorCode.FILE_GENERATE_FAILED, ex.getErrorCode());
        ArgumentCaptor<ReportResultRequest> captor = ArgumentCaptor.forClass(ReportResultRequest.class);
        verify(coreClient).reportResult(eq(BATCH_NO), captor.capture());
        assertEquals(Boolean.FALSE, captor.getValue().getSuccess());
        assertEquals("上传 MinIO 失败 objectKey=" + OBJECT_KEY, captor.getValue().getErrorMsg());
    }

    @Test
    @DisplayName("失败回调 core 本身异常：记录日志但不掩盖原始异常")
    void failureCallbackErrorDoesNotHideOriginal() {
        when(coreClient.getPayload(2L)).thenReturn(JsonData.buildSuccess(payload()));
        doThrow(new BizException(FileErrorCode.FILE_GENERATE_FAILED, "文件生成失败 batchNo=" + BATCH_NO,
            new IllegalStateException("上传 MinIO 失败")))
            .when(generator).generate(eq(BATCH_NO), any(ReportPayload.class));
        when(coreClient.reportResult(eq(BATCH_NO), any(ReportResultRequest.class)))
            .thenThrow(new RuntimeException("connect timeout"));

        BizException ex = assertThrows(BizException.class, () -> processor.process(BATCH_NO, 2L));

        assertEquals(FileErrorCode.FILE_GENERATE_FAILED, ex.getErrorCode());
        assertEquals("上传 MinIO 失败", ex.getCause().getMessage());
    }

    @Test
    @DisplayName("成功回调 core 失败：抛 CALLBACK_FAILED，不能 markFailed（文件已生成成功）")
    void successCallbackFailure() {
        when(coreClient.getPayload(2L)).thenReturn(JsonData.buildSuccess(payload()));
        when(artifactMapper.selectOne(any())).thenReturn(artifact(1, OBJECT_KEY));
        when(coreClient.reportResult(eq(BATCH_NO), any(ReportResultRequest.class)))
            .thenThrow(new RuntimeException("read timeout"));

        BizException ex = assertThrows(BizException.class, () -> processor.process(BATCH_NO, 2L));

        assertEquals(FileErrorCode.CALLBACK_FAILED, ex.getErrorCode());
        verify(artifactService, never()).markFailed(anyString(), anyString());
    }

    @Test
    @DisplayName("成功回调返回非 0 code：同样抛 CALLBACK_FAILED 供 MQ 重试补发")
    void successCallbackNonZeroCode() {
        when(coreClient.getPayload(2L)).thenReturn(JsonData.buildSuccess(payload()));
        when(artifactMapper.selectOne(any())).thenReturn(artifact(1, OBJECT_KEY));
        when(coreClient.reportResult(eq(BATCH_NO), any(ReportResultRequest.class)))
            .thenReturn(JsonData.buildCodeAndMsg(400000, "当前批次状态不允许回调"));

        BizException ex = assertThrows(BizException.class, () -> processor.process(BATCH_NO, 2L));
        assertEquals(FileErrorCode.CALLBACK_FAILED, ex.getErrorCode());
    }

    @Test
    @DisplayName("生成成功但查不到 objectKey：通知 core 失败并抛 CALLBACK_FAILED")
    void artifactMissingAfterGenerate() {
        when(coreClient.getPayload(2L)).thenReturn(JsonData.buildSuccess(payload()));
        when(artifactMapper.selectOne(any())).thenReturn(null);
        when(coreClient.reportResult(eq(BATCH_NO), any(ReportResultRequest.class))).thenReturn(JsonData.buildSuccess());

        BizException ex = assertThrows(BizException.class, () -> processor.process(BATCH_NO, 2L));
        assertEquals(FileErrorCode.CALLBACK_FAILED, ex.getErrorCode());
    }

    @Test
    @DisplayName("retrySuccessCallback：已成功批次补发成功回调；非成功状态不调用 core")
    void retrySuccessCallback() {
        when(artifactMapper.selectOne(any())).thenReturn(artifact(1, OBJECT_KEY));
        when(coreClient.reportResult(eq(BATCH_NO), any(ReportResultRequest.class))).thenReturn(JsonData.buildSuccess());
        processor.retrySuccessCallback(BATCH_NO);
        verify(coreClient).reportResult(eq(BATCH_NO), any(ReportResultRequest.class));

        when(artifactMapper.selectOne(any())).thenReturn(artifact(2, null));
        processor.retrySuccessCallback(BATCH_NO);
        verify(coreClient).reportResult(eq(BATCH_NO), any(ReportResultRequest.class));
    }
}
