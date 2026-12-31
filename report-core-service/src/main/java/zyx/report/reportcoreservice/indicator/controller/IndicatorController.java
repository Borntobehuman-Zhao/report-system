package zyx.report.reportcoreservice.indicator.controller;

import lombok.RequiredArgsConstructor;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.*;
import zyx.report.common.result.JsonData;
import zyx.report.reportcoreservice.auth.annotation.RequireRole;
import zyx.report.reportcoreservice.auth.enums.RoleEnum;
import zyx.report.reportcoreservice.indicator.dto.IndicatorNode;
import zyx.report.reportcoreservice.indicator.dto.IndicatorSaveDTO;
import zyx.report.reportcoreservice.indicator.dto.ValidationGroups;
import zyx.report.reportcoreservice.indicator.entity.BizIndicator;
import zyx.report.reportcoreservice.indicator.service.IndicatorService;

import java.util.List;

/**
 * 指标字典 HTTP 接口：列表/树查询、新增、修改、详情。仅管理员可维护。
 */
@RestController
@RequestMapping("/indicator")
@RequiredArgsConstructor
@RequireRole(RoleEnum.ADMIN)
public class IndicatorController {
    private final IndicatorService indicatorService;


    /**
     * 查某张报表下的全部指标节点
     * 访问：http://localhost:9102/indicator/list?reportId=1 访问地址
     *
     * @param reportId 报表id
     * @return 对应节点
     */
    @GetMapping("/list")
    public List<BizIndicator> list(@RequestParam Long reportId) {
        return indicatorService.selectByReport(reportId);
    }

    @GetMapping("/tree")
    public JsonData<List<IndicatorNode>> tree(@RequestParam Long reportId) {
        return JsonData.buildSuccess(indicatorService.selectTree(reportId));
    }

    @PostMapping
    public JsonData<Long> create(@RequestBody @Validated(ValidationGroups.Create.class) IndicatorSaveDTO dto) {
        return JsonData.buildSuccess(indicatorService.create(dto));
    }

    @PutMapping
    public JsonData<Void> update(@RequestBody @Validated(ValidationGroups.Update.class) IndicatorSaveDTO dto) {
        indicatorService.update(dto);
        return JsonData.buildSuccess();
    }

    @PutMapping("/{id}/disable")
    public JsonData<Void> disable(@PathVariable Long id) {
        indicatorService.disable(id);
        return JsonData.buildSuccess();
    }

    @GetMapping("/{id}")
    public JsonData<BizIndicator> detail(@PathVariable Long id) {
        return JsonData.buildSuccess(indicatorService.detail(id));
    }
}
