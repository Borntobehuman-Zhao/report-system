package zyx.report.reportcoreservice.indicator.controller;

import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import zyx.report.reportcoreservice.common.result.JsonData;
import zyx.report.reportcoreservice.indicator.dto.IndicatorNode;
import zyx.report.reportcoreservice.indicator.entity.BizIndicator;
import zyx.report.reportcoreservice.indicator.service.IndicatorService;

import java.util.List;

@RestController
@RequestMapping("/indicator")
@RequiredArgsConstructor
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
}
