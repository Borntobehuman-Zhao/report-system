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

@Component
@Slf4j
@RequiredArgsConstructor
public class ReportCompensationJob {

    private final BizReportRecordMapper reportRecordMapper;
    private final ReportService reportService;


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

    private List<BizReportRecord> selectStale(LocalDateTime threshold) {
        return reportRecordMapper.selectList(new LambdaQueryWrapper<BizReportRecord>()
            .eq(BizReportRecord::getReportStatus, 0)
            .lt(BizReportRecord::getUpdateTime, threshold)
            .orderByAsc(BizReportRecord::getUpdateTime)
            .last("limit 100"));
    }
}
