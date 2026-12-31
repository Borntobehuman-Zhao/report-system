package zyx.report.reportcoreservice.report.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import zyx.report.common.exception.BizException;
import zyx.report.reportcoreservice.common.enums.BizCodeEnum;
import zyx.report.reportcoreservice.common.enums.BizStatus;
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

/**
 * core 内部接口服务（W5D6）：供 file-service 通过 Feign 调用。
 * 1) 回查上报 payload：fill_data → fill_task → report_task + fill_item/indicator；
 * 2) 接收文件生成结果回调：短事务内 CAS 更新 biz_report_record(0→1/2) + biz_fill_data(4→5/6)。
 */
@Service
@RequiredArgsConstructor
@Slf4j
public class InternalReportService {

    /** 单填报主体项目，暂无企业表，先用固定示例企业名 */
    private static final String DEFAULT_COMPANY_NAME = "示例企业";
    /** 与 biz_report_record.error_msg VARCHAR(512) 对齐 */
    private static final int ERROR_MSG_MAX_LENGTH = 512;

    private final BizFillDataMapper fillDataMapper;
    private final BizFillTaskMapper fillTaskMapper;
    private final BizReportTaskMapper reportTaskMapper;
    private final BizFillItemMapper fillItemMapper;
    private final BizReportRecordMapper reportRecordMapper;

    /**
     * 回查生成 XML 所需数据：任务名取 biz_report_task.task_name，周期取 task.period，
     * 指标项关联 biz_indicator 拿 indicator_code，按 sort_no 排序。
     */
    public ReportPayloadVO getPayload(Long fillDataId) {
        if (fillDataId == null || fillDataId <= 0) {
            throw new BizException(BizCodeEnum.PARAM_ERROR, "参数错误 fillDataId=" + fillDataId);
        }
        BizFillData fillData = fillDataMapper.selectById(fillDataId);
        if (fillData == null) {
            throw new BizException(BizCodeEnum.FILL_DATA_NOT_FOUND, "填报数据不存在 fillDataId=" + fillDataId);
        }
        BizFillTask fillTask = fillTaskMapper.selectById(fillData.getFillTaskId());
        if (fillTask == null) {
            throw new BizException(BizCodeEnum.TASK_NOT_FOUND, "填报任务不存在 fillTaskId=" + fillData.getFillTaskId());
        }
        BizReportTask reportTask = reportTaskMapper.selectById(fillTask.getReportTaskId());
        if (reportTask == null) {
            throw new BizException(BizCodeEnum.TASK_NOT_FOUND, "上报任务不存在 reportTaskId=" + fillTask.getReportTaskId());
        }
        List<ReportItemVO> items = fillItemMapper.selectPayloadItems(fillDataId);

        ReportPayloadVO vo = new ReportPayloadVO();
        vo.setTaskName(reportTask.getTaskName());
        vo.setCompanyName(DEFAULT_COMPANY_NAME);
        vo.setPeriod(reportTask.getPeriod());
        vo.setItems(items);
        return vo;
    }

    /**
     * 处理 file-service 的结果回调（幂等 + 短事务）：
     * 1. 批次已是目标终态（重复回调）直接返回成功，保证 Feign 重试安全；
     * 2. 只有处理中(0) 才能 CAS 改成成功(1)/失败(2)，并写 file_url / error_msg；
     * 3. 同事务把填报数据从 4(上报中) CAS 到 5(已上报)/6(上报失败)，任何一步失败整体回滚。
     */
    @Transactional(rollbackFor = Exception.class)
    public void handleResult(String batchNo, ReportResultDTO dto) {
        if (batchNo == null || batchNo.isBlank()) {
            throw new BizException(BizCodeEnum.PARAM_ERROR, "参数错误 batchNo为空");
        }
        if (dto == null || dto.getSuccess() == null) {
            throw new BizException(BizCodeEnum.PARAM_ERROR, "参数错误 回调结果为空 batchNo=" + batchNo);
        }
        boolean success = dto.getSuccess();
        if (success && (dto.getFileUrl() == null || dto.getFileUrl().isBlank())) {
            throw new BizException(BizCodeEnum.PARAM_ERROR, "成功回调缺少 fileUrl batchNo=" + batchNo);
        }

        BizReportRecord record = reportRecordMapper.selectOne(
            new LambdaQueryWrapper<BizReportRecord>().eq(BizReportRecord::getBatchNo, batchNo));
        if (record == null) {
            throw new BizException(BizCodeEnum.REPORT_RECORD_NOT_FOUND, "上报批次不存在 batchNo=" + batchNo);
        }

        int target = success ? 1 : 2;
        Integer current = record.getReportStatus();
        // 幂等：同一结果的重复回调直接返回，避免 Feign 重试/消息重投把已终态批次判错
        if (Integer.valueOf(target).equals(current)) {
            log.info("上报结果回调幂等命中 batchNo={} status={}", batchNo, target);
            return;
        }
        if (current == null || current != 0) {
            throw new BizException(BizCodeEnum.PARAM_ERROR,
                "当前批次状态不允许回调 batchNo=" + batchNo + " status=" + current);
        }

        String fileUrl = success ? dto.getFileUrl() : null;
        String errorMsg = success ? null : normalizeErrorMsg(dto.getErrorMsg());
        int rows = reportRecordMapper.casResult(batchNo, 0, target, fileUrl, errorMsg);
        if (rows == 0) {
            // 并发回调：再查一次，若已被改成同一终态则视为幂等成功，否则提示稍后重试
            BizReportRecord latest = reportRecordMapper.selectOne(
                new LambdaQueryWrapper<BizReportRecord>().eq(BizReportRecord::getBatchNo, batchNo));
            if (latest != null && Integer.valueOf(target).equals(latest.getReportStatus())) {
                log.info("上报结果回调并发幂等命中 batchNo={} status={}", batchNo, target);
                return;
            }
            throw new BizException(BizCodeEnum.REPORT_SUBMIT_PROCESSING, "批次状态已变化，稍后重试 batchNo=" + batchNo);
        }

        int fromStatus = BizStatus.REPORTING.getCode();
        int toStatus = success ? BizStatus.REPORTED.getCode() : BizStatus.REPORT_FAILED.getCode();
        int fillRows = fillDataMapper.casStatus(record.getFillDataId(), fromStatus, toStatus);
        if (fillRows == 0) {
            // 抛异常让事务回滚：避免 record 已终态但 fill_data 还停在上报中
            throw new BizException(BizCodeEnum.STATUS_TRANSITION_DENIED,
                "填报数据状态迁移失败 fillDataId=" + record.getFillDataId() + " " + fromStatus + "->" + toStatus);
        }
        log.info("上报结果回调处理成功 batchNo={} success={} fillDataId={} fileUrl={}",
            batchNo, success, record.getFillDataId(), fileUrl);
    }

    /**
     * 失败信息兜底与截断：空值用“文件生成失败”，超过 512 字符按字符截断（VARCHAR(512)）。
     */
    private String normalizeErrorMsg(String errorMsg) {
        if (errorMsg == null || errorMsg.isBlank()) {
            return "文件生成失败";
        }
        String trimmed = errorMsg.trim();
        return trimmed.length() <= ERROR_MSG_MAX_LENGTH ? trimmed : trimmed.substring(0, ERROR_MSG_MAX_LENGTH);
    }
}
