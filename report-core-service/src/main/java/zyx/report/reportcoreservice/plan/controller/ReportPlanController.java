package zyx.report.reportcoreservice.plan.controller;

import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import zyx.report.common.result.JsonData;
import zyx.report.reportcoreservice.auth.annotation.RequireRole;
import zyx.report.reportcoreservice.auth.enums.RoleEnum;
import zyx.report.reportcoreservice.plan.dto.PlanCreateDTO;
import zyx.report.reportcoreservice.plan.dto.PlanVO;
import zyx.report.reportcoreservice.plan.service.ReportPlanService;

import java.util.List;

/**
 * 报送计划接口（仅管理员）：计划列表、新建、启停、立即生成当期任务。
 * 计划是任务模板，调度器按计划 cron 自动生成 biz_report_task。
 */
@RestController
@RequestMapping("/plan")
@RequiredArgsConstructor
@RequireRole(RoleEnum.ADMIN)
public class ReportPlanController {

    private final ReportPlanService reportPlanService;

    @GetMapping("/list")
    public JsonData<List<PlanVO>> list() {
        return JsonData.buildSuccess(reportPlanService.list());
    }

    @PostMapping
    public JsonData<Long> create(@RequestBody @Valid PlanCreateDTO dto) {
        return JsonData.buildSuccess(reportPlanService.create(dto));
    }

    /**
     * 启用/停用计划（status: 1启用 0停用）
     */
    @PutMapping("/{id}/status")
    public JsonData<Void> updateStatus(@PathVariable Long id, @RequestParam Integer status) {
        reportPlanService.updateStatus(id, status);
        return JsonData.buildSuccess();
    }

    /**
     * 立即生成当期任务（演示/补生成用），返回生成的任务编码
     */
    @PostMapping("/{id}/generate")
    public JsonData<String> generateNow(@PathVariable Long id) {
        return JsonData.buildSuccess(reportPlanService.generateNow(id));
    }
}
