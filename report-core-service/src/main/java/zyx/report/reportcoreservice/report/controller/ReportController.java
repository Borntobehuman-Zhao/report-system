package zyx.report.reportcoreservice.report.controller;

import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import zyx.report.common.exception.BizException;
import zyx.report.common.result.JsonData;
import zyx.report.reportcoreservice.report.service.ReportService;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * 上报 HTTP 接口：提交上报、并发幂等测试、手动重试。
 */
@RestController
@RequestMapping("/report")
@RequiredArgsConstructor
public class ReportController {

    private final ReportService reportService;

    @PostMapping("/{fillDataId}/submit-report")
    public JsonData<String> submitReport(@PathVariable Long fillDataId) {
        return JsonData.buildSuccess(reportService.submitReport(fillDataId));
    }

    /**
     * 并发重复上报验证：n 个线程同时打 submitReport，期望只有 1 个成功，其余 140002，不能出现 500000
     */
    @PostMapping("/{fillDataId}/submit-report-concurrent")
    public JsonData<Map<String, Object>> submitReportConcurrent(
        @PathVariable Long fillDataId,
        @RequestParam(defaultValue = "5") int n) throws InterruptedException {

        ExecutorService pool = Executors.newFixedThreadPool(n);
        CountDownLatch start = new CountDownLatch(1);
        CountDownLatch done = new CountDownLatch(n);
        AtomicInteger success = new AtomicInteger();
        Map<String, Integer> errors = new ConcurrentHashMap<>();

        for (int i = 0; i < n; i++) {
            pool.submit(() -> {
                try {
                    start.await();
                    reportService.submitReport(fillDataId);
                    success.incrementAndGet();
                } catch (Exception e) {
                    String key = e instanceof BizException be
                        ? String.valueOf(be.getErrorCode().getCode())
                        : e.getClass().getSimpleName();
                    errors.merge(key, 1, Integer::sum);
                } finally {
                    done.countDown();
                }
            });
        }

        start.countDown();
        done.await();
        pool.shutdown();

        Map<String, Object> result = new LinkedHashMap<>();
        result.put("threads", n);
        result.put("success", success.get());
        result.put("errors", errors);
        return JsonData.buildSuccess(result);
    }

    @PostMapping("/{batchNo}/retry")
    public JsonData<String> retryReport(@PathVariable String batchNo) {
        return JsonData.buildSuccess(reportService.retryReport(batchNo));
    }
}
