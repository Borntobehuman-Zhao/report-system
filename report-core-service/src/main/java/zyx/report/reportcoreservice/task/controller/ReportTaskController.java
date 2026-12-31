package zyx.report.reportcoreservice.task.controller;

import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;
import zyx.report.common.result.JsonData;
import zyx.report.reportcoreservice.task.dto.ReportTaskCreateDTO;
import zyx.report.reportcoreservice.task.entity.BizReportTask;
import zyx.report.reportcoreservice.task.service.ReportTaskService;

/**
 * 上报任务 HTTP 接口：创建任务、发布任务、查询任务。
 */
@RestController
@RequestMapping("/task")
@RequiredArgsConstructor
public class ReportTaskController {

    private final ReportTaskService reportTaskService;

    @PostMapping
    public JsonData<Long> create(@RequestBody @Valid ReportTaskCreateDTO dto) {
        return JsonData.buildSuccess(reportTaskService.create(dto));
    }

    @PostMapping("/{id}/publish")
    public JsonData<Integer> publish(@PathVariable Long id) {
        return JsonData.buildSuccess(reportTaskService.publish(id));
    }

    @GetMapping("/{id}")
    public JsonData<BizReportTask> detail(@PathVariable Long id) {
        return JsonData.buildSuccess(reportTaskService.detail(id));
    }
}
