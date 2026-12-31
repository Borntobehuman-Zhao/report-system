package zyx.report.reportcoreservice.task.controller;

import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;
import zyx.report.common.result.JsonData;
import zyx.report.reportcoreservice.auth.annotation.RequireRole;
import zyx.report.reportcoreservice.auth.enums.RoleEnum;
import zyx.report.reportcoreservice.task.dto.ReportTaskCreateDTO;
import zyx.report.reportcoreservice.task.dto.ReportTaskVO;
import zyx.report.reportcoreservice.task.service.ReportTaskService;

import java.util.List;

/**
 * 上报任务 HTTP 接口：创建任务、发布任务、查询任务。仅管理员可操作。
 */
@RestController
@RequestMapping("/task")
@RequiredArgsConstructor
@RequireRole(RoleEnum.ADMIN)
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

    /**
     * 任务列表（前端任务管理页）
     */
    @GetMapping("/list")
    public JsonData<List<ReportTaskVO>> list() {
        return JsonData.buildSuccess(reportTaskService.list());
    }

    @GetMapping("/{id}")
    public JsonData<ReportTaskVO> detail(@PathVariable Long id) {
        return JsonData.buildSuccess(reportTaskService.detail(id));
    }
}
