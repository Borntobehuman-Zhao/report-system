package zyx.report.reportcoreservice.plan.job;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import zyx.report.reportcoreservice.plan.service.ReportPlanService;

/**
 * 报送计划调度器：默认每 60 秒扫描一次 biz_report_plan 中启用且到点的计划，自动生成上报任务。
 * 扫描间隔可用配置 report.plan.scheduler-delay 覆盖（毫秒），便于本地演示/测试。
 */
@Component
@Slf4j
@RequiredArgsConstructor
public class ReportPlanScheduler {

    private final ReportPlanService reportPlanService;

    @Scheduled(fixedDelayString = "${report.plan.scheduler-delay:60000}")
    public void generateDuePlans() {
        int count = reportPlanService.generateDuePlans();
        if (count > 0) {
            log.info("报送计划自动生成任务数量={}", count);
        }
    }
}
