package zyx.report.reportcoreservice.report.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import zyx.report.reportcoreservice.common.enums.BizCodeEnum;
import zyx.report.reportcoreservice.common.enums.BizStatus;
import zyx.report.reportcoreservice.common.exception.BizException;
import zyx.report.reportcoreservice.fill.mapper.BizFillDataMapper;
import zyx.report.reportcoreservice.outbox.entity.SysOutbox;
import zyx.report.reportcoreservice.outbox.mapper.SysOutboxMapper;
import zyx.report.reportcoreservice.report.entity.BizReportRecord;
import zyx.report.reportcoreservice.report.mapper.BizReportRecordMapper;
import zyx.report.reportcoreservice.report.support.BatchNoGenerator;

import java.util.List;

@Service
@RequiredArgsConstructor
@Slf4j
public class ReportService {

    private final BizReportRecordMapper reportRecordMapper;
    private final SysOutboxMapper outboxMapper;
    private final BizFillDataMapper fillDataMapper;
    private final ObjectMapper objectMapper;
    private static final String TOPIC_REPORT_GENERATE = "report-file-generate";

    @Transactional(rollbackFor = Exception.class)
    public String submitReport(Long fillDataId) {
        if (fillDataId == null || fillDataId <= 0) {
            throw new BizException(BizCodeEnum.PARAM_ERROR, "参数错误，上报id有问题  fillDataId= " + fillDataId);
        }
        String batchNo = BatchNoGenerator.generate(fillDataId);
        BizReportRecord reportRecord = reportRecordMapper.selectOne(new LambdaQueryWrapper<BizReportRecord>().eq(BizReportRecord::getBatchNo, batchNo));
        if (reportRecord != null) {
            return handleExisting(reportRecord);
        }

        //写入上报记录表
        BizReportRecord bizReportRecord = new BizReportRecord();
        bizReportRecord.setReportStatus(0);
        bizReportRecord.setBatchNo(batchNo);
        bizReportRecord.setRetryCount(0);
        bizReportRecord.setFillDataId(fillDataId);
        reportRecordMapper.insert(bizReportRecord);

        //CAS校验
        int rows = fillDataMapper.casStatus(fillDataId, BizStatus.WAIT_REPORT.getCode(), BizStatus.REPORTING.getCode());
        if (rows == 0) {
            throw new BizException(BizCodeEnum.STATUS_TRANSITION_DENIED, "状态修改不对 fillDataId= " + fillDataId);
        }

        //计入本地消息表
        SysOutbox sysOutbox = new SysOutbox();
        sysOutbox.setBizKey(batchNo);
        sysOutbox.setTopic(TOPIC_REPORT_GENERATE);
        sysOutbox.setPayload(buildPayload(batchNo, fillDataId));
        outboxMapper.insert(sysOutbox);

        return batchNo;
    }

    private String handleExisting(BizReportRecord existing) {
        log.info("幂等命中 batchNo={} status={}", existing.getBatchNo(), existing.getReportStatus());
        Integer reportStatus = existing.getReportStatus();
        if (reportStatus == 0L) {
            throw new BizException(BizCodeEnum.REPORT_SUBMIT_PROCESSING, "正在上报稍后查询 BizReportRecord= " + existing);
        } else if (reportStatus == 2L) {
            throw new BizException(BizCodeEnum.REPORT_SUBMIT_FAILED, "上次上报失败，请重新上报 BizReportRecord= " + existing);
        } else if (reportStatus == 1L) {
            log.info("认领成功 batchNo={} status={}", existing.getBatchNo(), existing.getReportStatus());
            return existing.getBatchNo();
        } else {
            throw new BizException(BizCodeEnum.PARAM_ERROR, "参数错误 BizReportRecord= " + existing);
        }
    }

    private String buildPayload(String batchNo, Long fillDataId) {
        return objectMapper.createObjectNode().put("batchNo", batchNo).put("fillDataId", fillDataId).toString();
    }

}
