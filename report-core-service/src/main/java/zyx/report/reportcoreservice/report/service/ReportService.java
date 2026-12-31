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
import zyx.report.common.exception.BizException;
import zyx.report.reportcoreservice.fill.mapper.BizFillDataMapper;
import zyx.report.reportcoreservice.outbox.entity.SysOutbox;
import zyx.report.reportcoreservice.outbox.mapper.SysOutboxMapper;
import zyx.report.reportcoreservice.report.entity.BizReport;
import zyx.report.reportcoreservice.report.entity.BizReportRecord;
import zyx.report.reportcoreservice.report.mapper.BizReportMapper;
import zyx.report.reportcoreservice.report.mapper.BizReportRecordMapper;
import zyx.report.reportcoreservice.report.support.BatchNoGenerator;

import java.time.LocalDateTime;
import java.util.List;


/**
 * 上报核心服务（W4）：
 * submitReport 幂等提交（record + CAS 状态 + outbox 同事务）→ OutboxRelayJob 发 MQ → 回调/补偿更新状态。
 * <p>
 * 幂等键：batchNo = RPT_{fillDataId}_{yyyyMMdd}（BatchNoGenerator），同一天重复提交复用同一批次号；
 * 并发入口依赖 biz_report_record.batch_no 唯一索引兜底，冲突后在事务外回查已有记录。
 */
@Service
@RequiredArgsConstructor
@Slf4j
public class ReportService {

    private final BizReportRecordMapper reportRecordMapper;
    private final BizReportMapper reportMapper;
    private final SysOutboxMapper outboxMapper;
    private final BizFillDataMapper fillDataMapper;
    private final ObjectMapper objectMapper;
    private final TransactionTemplate transactionTemplate;
    private static final String TOPIC_REPORT_GENERATE = "report-file-generate";

    /**
     * 报表定义列表（前端下拉框用）：只返回启用中的报表，按 sort_no 排序
     */
    public List<BizReport> listReports() {
        return reportMapper.selectList(new LambdaQueryWrapper<BizReport>()
            .eq(BizReport::getStatus, 1)
            .orderByAsc(BizReport::getSortNo));
    }

    /**
     * 上报批次列表（前端上报管理页用）：按 id 倒序取最近 100 条；
     * fillDataId 非空时只查该填报数据对应的批次。
     */
    public List<BizReportRecord> listRecords(Long fillDataId) {
        LambdaQueryWrapper<BizReportRecord> wrapper = new LambdaQueryWrapper<BizReportRecord>()
            .orderByDesc(BizReportRecord::getId)
            .last("limit 100");
        if (fillDataId != null) {
            wrapper.eq(BizReportRecord::getFillDataId, fillDataId);
        }
        return reportRecordMapper.selectList(wrapper);
    }


    /**
     * 提交上报（幂等入口）。
     * 注意：方法上不能加 @Transactional！否则 TransactionTemplate 会加入外层事务，
     * DuplicateKeyException 后无法在事务外回查，回滚会把整个事务标成 rollback-only。
     * 流程：生成批次号 → 编程式短事务 doSubmitReport → 唯一键冲突时事务外查已有记录按状态幂等返回。
     */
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

    /**
     * 短事务内的提交逻辑：幂等读 → 插入上报批次记录 → CAS 3(待上报)→4(上报中) → 插入 outbox。
     * 四步同一事务，任何一步失败整体回滚；outbox 只放 batchNo/fillDataId，不放业务快照。
     */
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


    /**
     * 幂等命中已有批次记录时的统一返回：
     * 0 处理中 → 提示稍后查询；2 失败 → 提示重新上报；1 成功 → 直接返回 batchNo。
     */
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

    /**
     * outbox 消息体：只放 batchNo 和 fillDataId，消费端凭 ID 回查最新数据。
     */
    private String buildPayload(String batchNo, Long fillDataId) {
        return objectMapper.createObjectNode().put("batchNo", batchNo).put("fillDataId", fillDataId).toString();
    }

    /**
     * 手动重试失败批次（W4D5）：
     * 校验批次状态 → report_record CAS 2→0 且 retry_count+1 → fill_data 6(上报失败)→3(待上报)→4(上报中) → 补插 outbox。
     * 全程一个事务，复用原 batchNo，不新建批次。
     */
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

    /**
     * 超时批次补偿接管（W4D5）：先 CAS 刷新 update_time 抢占接管权（rows=1 才算抢到），
     * 抢到后补插一条同 batchNo 的 outbox 消息；抢不到说明别人已接管/已更新，直接跳过。
     */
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
