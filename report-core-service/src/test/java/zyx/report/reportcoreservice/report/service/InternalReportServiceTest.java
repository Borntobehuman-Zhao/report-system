package zyx.report.reportcoreservice.report.service;

import com.baomidou.mybatisplus.core.MybatisConfiguration;
import com.baomidou.mybatisplus.core.metadata.TableInfoHelper;
import org.apache.ibatis.builder.MapperBuilderAssistant;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import zyx.report.common.exception.BizException;
import zyx.report.reportcoreservice.common.enums.BizCodeEnum;
import zyx.report.reportcoreservice.fill.entity.BizFillData;
import zyx.report.reportcoreservice.fill.mapper.BizFillDataMapper;
import zyx.report.reportcoreservice.fill.mapper.BizFillItemMapper;
import zyx.report.reportcoreservice.report.dto.ReportItemVO;
import zyx.report.reportcoreservice.report.dto.ReportPayloadVO;
import zyx.report.reportcoreservice.report.dto.ReportResultDTO;
import zyx.report.reportcoreservice.report.entity.BizReportRecord;
import zyx.report.reportcoreservice.report.mapper.BizReportRecordMapper;
import zyx.report.reportcoreservice.task.entity.BizFillTask;
import zyx.report.reportcoreservice.task.entity.BizReportTask;
import zyx.report.reportcoreservice.task.mapper.BizFillTaskMapper;
import zyx.report.reportcoreservice.task.mapper.BizReportTaskMapper;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * InternalReportService 单测：覆盖 payload 回查与结果回调的幂等/失败/状态迁移分支。
 */
class InternalReportServiceTest {

    private final BizFillDataMapper fillDataMapper = mock(BizFillDataMapper.class);
    private final BizFillTaskMapper fillTaskMapper = mock(BizFillTaskMapper.class);
    private final BizReportTaskMapper reportTaskMapper = mock(BizReportTaskMapper.class);
    private final BizFillItemMapper fillItemMapper = mock(BizFillItemMapper.class);
    private final BizReportRecordMapper reportRecordMapper = mock(BizReportRecordMapper.class);
    private final InternalReportService service = new InternalReportService(
        fillDataMapper, fillTaskMapper, reportTaskMapper, fillItemMapper, reportRecordMapper);

    /** 纯 Mockito 单测需要手动初始化 MP 实体元数据，LambdaQueryWrapper 才能解析列名 */
    @BeforeAll
    static void initTableInfo() {
        TableInfoHelper.initTableInfo(new MapperBuilderAssistant(new MybatisConfiguration(), ""), BizReportRecord.class);
    }

    private void stubPayloadChain() {
        BizFillData fillData = new BizFillData();
        fillData.setId(2L);
        fillData.setFillTaskId(2L);
        fillData.setReportId(2L);
        when(fillDataMapper.selectById(2L)).thenReturn(fillData);

        BizFillTask fillTask = new BizFillTask();
        fillTask.setId(2L);
        fillTask.setReportTaskId(1L);
        when(fillTaskMapper.selectById(2L)).thenReturn(fillTask);

        BizReportTask reportTask = new BizReportTask();
        reportTask.setId(1L);
        reportTask.setTaskName("2026年四季度国资上报");
        reportTask.setPeriod("2026Q4");
        when(reportTaskMapper.selectById(1L)).thenReturn(reportTask);

        ReportItemVO item = new ReportItemVO();
        item.setCode("0101");
        item.setValue("1200.00");
        when(fillItemMapper.selectPayloadItems(2L)).thenReturn(List.of(item));
    }

    @Test
    @DisplayName("getPayload：正确组装任务名/企业/周期/指标项")
    void getPayloadOk() {
        stubPayloadChain();

        ReportPayloadVO vo = service.getPayload(2L);

        assertEquals("2026年四季度国资上报", vo.getTaskName());
        assertEquals("示例企业", vo.getCompanyName());
        assertEquals("2026Q4", vo.getPeriod());
        assertEquals(1, vo.getItems().size());
        assertEquals("0101", vo.getItems().get(0).getCode());
        assertEquals("1200.00", vo.getItems().get(0).getValue());
    }

    @Test
    @DisplayName("getPayload：fillDataId 非法/不存在/填报任务不存在/上报任务不存在分别抛对应业务异常")
    void getPayloadErrors() {
        BizException e1 = assertThrows(BizException.class, () -> service.getPayload(0L));
        assertEquals(BizCodeEnum.PARAM_ERROR, e1.getErrorCode());

        when(fillDataMapper.selectById(999L)).thenReturn(null);
        BizException e2 = assertThrows(BizException.class, () -> service.getPayload(999L));
        assertEquals(BizCodeEnum.FILL_DATA_NOT_FOUND, e2.getErrorCode());

        BizFillData fillData = new BizFillData();
        fillData.setId(3L);
        fillData.setFillTaskId(33L);
        when(fillDataMapper.selectById(3L)).thenReturn(fillData);
        when(fillTaskMapper.selectById(33L)).thenReturn(null);
        BizException e3 = assertThrows(BizException.class, () -> service.getPayload(3L));
        assertEquals(BizCodeEnum.TASK_NOT_FOUND, e3.getErrorCode());

        BizFillTask fillTask = new BizFillTask();
        fillTask.setReportTaskId(44L);
        when(fillTaskMapper.selectById(33L)).thenReturn(fillTask);
        when(reportTaskMapper.selectById(44L)).thenReturn(null);
        BizException e4 = assertThrows(BizException.class, () -> service.getPayload(3L));
        assertEquals(BizCodeEnum.TASK_NOT_FOUND, e4.getErrorCode());
    }

    private BizReportRecord record(int status) {
        BizReportRecord r = new BizReportRecord();
        r.setBatchNo("RPT_2_20261231");
        r.setFillDataId(2L);
        r.setReportStatus(status);
        return r;
    }

    @Test
    @DisplayName("handleResult 成功：record 0→1 写 fileUrl，fill_data 4→5")
    void handleResultSuccess() {
        when(reportRecordMapper.selectOne(any())).thenReturn(record(0));
        when(reportRecordMapper.casResult("RPT_2_20261231", 0, 1, "report-file/RPT_2_20261231/RPT_2_20261231.zip", null)).thenReturn(1);
        when(fillDataMapper.casStatus(2L, 4, 5)).thenReturn(1);

        ReportResultDTO dto = new ReportResultDTO();
        dto.setSuccess(true);
        dto.setFileUrl("report-file/RPT_2_20261231/RPT_2_20261231.zip");
        service.handleResult("RPT_2_20261231", dto);

        verify(reportRecordMapper).casResult("RPT_2_20261231", 0, 1, "report-file/RPT_2_20261231/RPT_2_20261231.zip", null);
        verify(fillDataMapper).casStatus(2L, 4, 5);
    }

    @Test
    @DisplayName("handleResult 失败：record 0→2 写截断后的 errorMsg，fill_data 4→6")
    void handleResultFailure() {
        when(reportRecordMapper.selectOne(any())).thenReturn(record(0));
        when(reportRecordMapper.casResult(eq("RPT_2_20261231"), eq(0), eq(2), isNull(), anyString())).thenReturn(1);
        when(fillDataMapper.casStatus(2L, 4, 6)).thenReturn(1);

        ReportResultDTO dto = new ReportResultDTO();
        dto.setSuccess(false);
        dto.setErrorMsg("  " + "错".repeat(600));
        service.handleResult("RPT_2_20261231", dto);

        ArgumentCaptor<String> msgCaptor = ArgumentCaptor.forClass(String.class);
        verify(reportRecordMapper).casResult(eq("RPT_2_20261231"), eq(0), eq(2), isNull(), msgCaptor.capture());
        assertEquals(512, msgCaptor.getValue().length());
        assertTrue(msgCaptor.getValue().chars().allMatch(c -> c == '错'));
        verify(fillDataMapper).casStatus(2L, 4, 6);
    }

    @Test
    @DisplayName("handleResult 幂等：批次已是目标终态直接返回，不重复更新")
    void handleResultIdempotent() {
        when(reportRecordMapper.selectOne(any())).thenReturn(record(1));

        ReportResultDTO dto = new ReportResultDTO();
        dto.setSuccess(true);
        dto.setFileUrl("key");
        service.handleResult("RPT_2_20261231", dto);

        verify(reportRecordMapper, never()).casResult(anyString(), anyInt(), anyInt(), any(), any());
        verify(fillDataMapper, never()).casStatus(anyLong(), anyInt(), anyInt());
    }

    @Test
    @DisplayName("handleResult 冲突：批次已是失败终态，再收到成功回调抛业务异常")
    void handleResultConflict() {
        when(reportRecordMapper.selectOne(any())).thenReturn(record(2));

        ReportResultDTO dto = new ReportResultDTO();
        dto.setSuccess(true);
        dto.setFileUrl("key");
        BizException ex = assertThrows(BizException.class, () -> service.handleResult("RPT_2_20261231", dto));
        assertEquals(BizCodeEnum.PARAM_ERROR, ex.getErrorCode());
    }

    @Test
    @DisplayName("handleResult 成功回调缺 fileUrl / 参数为空：抛参数异常")
    void handleResultInvalidParams() {
        ReportResultDTO missingUrl = new ReportResultDTO();
        missingUrl.setSuccess(true);
        BizException e1 = assertThrows(BizException.class, () -> service.handleResult("B1", missingUrl));
        assertEquals(BizCodeEnum.PARAM_ERROR, e1.getErrorCode());

        BizException e2 = assertThrows(BizException.class, () -> service.handleResult("B1", null));
        assertEquals(BizCodeEnum.PARAM_ERROR, e2.getErrorCode());
    }

    @Test
    @DisplayName("handleResult：批次不存在 / fill_data 状态迁移失败 都抛异常（触发回滚）")
    void handleResultRecordMissingOrFillCasFail() {
        when(reportRecordMapper.selectOne(any())).thenReturn(null);
        ReportResultDTO dto = new ReportResultDTO();
        dto.setSuccess(false);
        BizException e1 = assertThrows(BizException.class, () -> service.handleResult("B1", dto));
        assertEquals(BizCodeEnum.REPORT_RECORD_NOT_FOUND, e1.getErrorCode());

        when(reportRecordMapper.selectOne(any())).thenReturn(record(0));
        when(reportRecordMapper.casResult(anyString(), anyInt(), anyInt(), any(), any())).thenReturn(1);
        when(fillDataMapper.casStatus(anyLong(), anyInt(), anyInt())).thenReturn(0);
        BizException e2 = assertThrows(BizException.class, () -> service.handleResult("RPT_2_20261231", dto));
        assertEquals(BizCodeEnum.STATUS_TRANSITION_DENIED, e2.getErrorCode());
    }
}
