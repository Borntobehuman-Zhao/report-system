package zyx.report.reportcoreservice.report.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;
import zyx.report.reportcoreservice.common.enums.BizCodeEnum;
import zyx.report.reportcoreservice.common.enums.BizStatus;
import zyx.report.reportcoreservice.common.exception.BizException;
import zyx.report.reportcoreservice.fill.mapper.BizFillDataMapper;
import zyx.report.reportcoreservice.outbox.entity.SysOutbox;
import zyx.report.reportcoreservice.outbox.mapper.SysOutboxMapper;
import zyx.report.reportcoreservice.report.entity.BizReportRecord;
import zyx.report.reportcoreservice.report.mapper.BizReportRecordMapper;
import zyx.report.reportcoreservice.report.support.BatchNoGenerator;

import java.time.LocalDateTime;


@Service
@RequiredArgsConstructor
@Slf4j
public class ReportService {

    private final BizReportRecordMapper reportRecordMapper;
    private final SysOutboxMapper outboxMapper;
    private final BizFillDataMapper fillDataMapper;
    private final ObjectMapper objectMapper;
    private final TransactionTemplate transactionTemplate;
    private static final String TOPIC_REPORT_GENERATE = "report-file-generate";


    public String submitReport(Long fillDataId) {
        if (fillDataId == null || fillDataId <= 0) {
            throw new BizException(BizCodeEnum.PARAM_ERROR, "参数错误，上报id有问题  fillDataId= " + fillDataId);
        }
        String batchNo = BatchNoGenerator.generate(fillDataId);
        try {
            return transactionTemplate.execute(status -> doSubmitReport(batchNo, fillDataId));
        } catch (DuplicateKeyException e) {
            log.info("唯一键冲突，转幂等回查 batchNo={}", batchNo);
            BizReportRecord existing = reportRecordMapper.selectOne(
                new LambdaQueryWrapper<BizReportRecord>().eq(BizReportRecord::getBatchNo, batchNo));
            if (existing == null) throw e;
            return handleExisting(existing);
        }
    }

    private String doSubmitReport(String batchNo, Long fillDataId) {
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
            return existing.getBatchNo();
        } else {
            throw new BizException(BizCodeEnum.PARAM_ERROR, "参数错误 BizReportRecord= " + existing);
        }
    }

    private String buildPayload(String batchNo, Long fillDataId) {
        return objectMapper.createObjectNode().put("batchNo", batchNo).put("fillDataId", fillDataId).toString();
    }

    @Transactional(rollbackFor = Exception.class)
    public String retryReport(String batchNo) {
        if (batchNo == null || batchNo.isBlank()) {
            throw new BizException(BizCodeEnum.PARAM_ERROR, "参数错误 batchNo为空");
        }
        BizReportRecord bizReportRecord = reportRecordMapper.selectOne(new LambdaQueryWrapper<BizReportRecord>().eq(BizReportRecord::getBatchNo, batchNo));

        if (bizReportRecord == null) {
            throw new BizException(BizCodeEnum.REPORT_RECORD_NOT_FOUND, "上报批次不存在 batchNo =" + batchNo);
        }

        Integer reportStatus = bizReportRecord.getReportStatus();
        if (reportStatus == 0) {
            throw new BizException(BizCodeEnum.REPORT_SUBMIT_PROCESSING, "正在上报 batchNo = " + batchNo);
        } else if (reportStatus == 1) {
            return batchNo;
        } else if (reportStatus == 2) {
            int rows = reportRecordMapper.update(null, new LambdaUpdateWrapper<BizReportRecord>()
                .set(BizReportRecord::getReportStatus, 0)
                .setSql("retry_count = retry_count + 1")
                .eq(BizReportRecord::getBatchNo, batchNo)
                .eq(BizReportRecord::getReportStatus, 2));
            if (rows == 0) {
                throw new BizException(BizCodeEnum.REPORT_SUBMIT_PROCESSING, "当前数据已经在修改,请稍后查询 batchNo = " + batchNo);
            }
        } else {
            throw new BizException(BizCodeEnum.PARAM_ERROR, "参数错误 batchNo = " + batchNo);
        }

        Long fillDataId = bizReportRecord.getFillDataId();
        int rows = fillDataMapper.casStatus(fillDataId, BizStatus.REPORT_FAILED.getCode(), BizStatus.WAIT_REPORT.getCode());
        if (rows == 0) {
            throw new BizException(BizCodeEnum.STATUS_TRANSITION_DENIED, "不符合流程转变  FillDataId=" + fillDataId);
        }

        rows = fillDataMapper.casStatus(fillDataId, BizStatus.WAIT_REPORT.getCode(), BizStatus.REPORTING.getCode());
        if (rows == 0) {
            throw new BizException(BizCodeEnum.STATUS_TRANSITION_DENIED, "不符合流程转变  FillDataId=" + fillDataId);
        }

        SysOutbox outbox = new SysOutbox();
        outbox.setBizKey(batchNo);
        outbox.setTopic(TOPIC_REPORT_GENERATE);
        outbox.setPayload(buildPayload(batchNo, fillDataId));
        outboxMapper.insert(outbox);
        return batchNo;
    }

    @Transactional(rollbackFor = Exception.class)
    public boolean redeliverStale(BizReportRecord record, LocalDateTime threshold) {
        int rows = reportRecordMapper.refreshStale(record.getBatchNo(), threshold);
        if (rows == 0) {
            log.info("接管未命中,跳过batchNo = {}", record.getBatchNo());
            return false;
        }
        SysOutbox outbox = new SysOutbox();
        outbox.setBizKey(record.getBatchNo());
        outbox.setTopic(TOPIC_REPORT_GENERATE);
        outbox.setPayload(buildPayload(record.getBatchNo(), record.getFillDataId()));
        outboxMapper.insert(outbox);
        log.info("补偿接管，batchNo = {},fillDataId = {}", record.getBatchNo(), record.getFillDataId());
        return true;
    }
}
