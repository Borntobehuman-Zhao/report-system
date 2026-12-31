package zyx.report.reportcoreservice.report.controller;

import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import zyx.report.common.result.JsonData;
import zyx.report.reportcoreservice.report.dto.ReportPayloadVO;
import zyx.report.reportcoreservice.report.dto.ReportResultDTO;
import zyx.report.reportcoreservice.report.service.InternalReportService;

/**
 * core 内部接口（W5D6）：只供 file-service 通过 Feign 调用，不走网关对外暴露。
 * 注意：网关路由只配了 /core/**、/file/**，/internal/** 不会被网关转发到公网。
 */
@RestController
@RequestMapping("/internal")
@RequiredArgsConstructor
public class InternalReportController {

    private final InternalReportService internalReportService;

    /**
     * 回查生成 XML 所需的上报数据。
     */
    @GetMapping("/fill-data/{fillDataId}/payload")
    public JsonData<ReportPayloadVO> getPayload(@PathVariable Long fillDataId) {
        return JsonData.buildSuccess(internalReportService.getPayload(fillDataId));
    }

    /**
     * 接收文件生成结果回调（成功带 fileUrl，失败带 errorMsg），幂等。
     */
    @PostMapping("/report/{batchNo}/result")
    public JsonData<Void> reportResult(@PathVariable String batchNo, @RequestBody ReportResultDTO dto) {
        internalReportService.handleResult(batchNo, dto);
        return JsonData.buildSuccess();
    }
}
