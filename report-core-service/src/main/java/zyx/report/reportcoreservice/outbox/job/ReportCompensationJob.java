package zyx.report.reportcoreservice.outbox.job;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import zyx.report.reportcoreservice.report.entity.BizReportRecord;
import zyx.report.reportcoreservice.report.mapper.BizReportRecordMapper;
import zyx.report.reportcoreservice.report.service.ReportService;

import java.time.LocalDateTime;
import java.util.List;

/**
 * 上报超时补偿任务（W4D5）：
 * 每 60s 扫描 report_status=0（处理中）且 update_time 超过 5 分钟未更新的批次，
 * 调 ReportService.redeliverStale 做条件接管并补发一条 outbox 消息，解决"消息丢了/消费端一直没回调"的兜底。
 */
@Component
@Slf4j
@RequiredArgsConstructor
public class ReportCompensationJob {

    private final BizReportRecordMapper reportRecordMapper;
    private final ReportService reportService;


    /**
     * 定时扫描 + 逐条补偿；单条失败只记录日志，不影响同批其他记录。
     */
    @Scheduled(fixedDelay = 60000)
    public void compensate() {
        LocalDateTime threshold = LocalDateTime.now().minusMinutes(5);
        List<BizReportRecord> bizReportRecords = selectStale(threshold);
        if (bizReportRecords.isEmpty()) {
            return;
        }
        int redelivered = 0;
        for (BizReportRecord record : bizReportRecords) {
            try {
                if (reportService.redeliverStale(record, threshold)) {
                    redelivered++;
                }
            } catch (Exception e) {
                log.error("补偿单条失败 batchNo={}", record.getBatchNo(), e);
            }
        }
        log.info("上报补偿完成 stale={} redelivered={}", bizReportRecords.size(), redelivered);
    }

    /**
     * 查询"处理中且超时"的上报批次：report_status=0 且 update_time < now-5min，按更新时间升序最多 100 条。
     */
    private List<BizReportRecord> selectStale(LocalDateTime threshold) {
        return reportRecordMapper.selectList(new LambdaQueryWrapper<BizReportRecord>()
            .eq(BizReportRecord::getReportStatus, 0)
            .lt(BizReportRecord::getUpdateTime, threshold)
            .orderByAsc(BizReportRecord::getUpdateTime)
            .last("limit 100"));
    }
}
