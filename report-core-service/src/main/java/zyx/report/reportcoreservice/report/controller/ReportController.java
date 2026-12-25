package zyx.report.reportcoreservice.report.controller;

import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import zyx.report.reportcoreservice.common.result.JsonData;
import zyx.report.reportcoreservice.report.service.ReportService;

@RestController
@RequestMapping("/report")
@RequiredArgsConstructor
public class ReportController {

    private final ReportService reportService;

    @PostMapping("/{fillDataId}/submit-report")
    public JsonData<String> submitReport(@PathVariable Long fillDataId) {
        return JsonData.buildSuccess(reportService.submitReport(fillDataId));
    }

    @PostMapping("/{batchNo}/retry")
    public JsonData<String> retryReport(@PathVariable String batchNo) {
        return JsonData.buildSuccess(reportService.retryReport(batchNo));
    }
}
