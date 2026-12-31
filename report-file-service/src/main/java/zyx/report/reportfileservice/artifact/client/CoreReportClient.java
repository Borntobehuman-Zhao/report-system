package zyx.report.reportfileservice.artifact.client;

import org.springframework.cloud.openfeign.FeignClient;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import zyx.report.common.result.JsonData;
import zyx.report.reportfileservice.artifact.dto.ReportPayload;
import zyx.report.reportfileservice.artifact.dto.ReportResultRequest;

/**
 * core-service 内部接口的 Feign 客户端（W5D6）。
 * 通过 Nacos 服务名 report-core-service 负载均衡调用，直接访问 core 的 /internal/**，不经过网关。
 * FeignConfig 关闭了自动重试并设置短超时；统一返回 core 的 JsonData 包装，调用方需检查 code==0。
 */
@FeignClient(name = "report-core-service", contextId = "coreReportClient", configuration = FeignConfig.class)
public interface CoreReportClient {

    /**
     * 回查生成报表 XML 所需的数据（任务名/企业/周期/指标项）。
     */
    @GetMapping("/internal/fill-data/{fillDataId}/payload")
    JsonData<ReportPayload> getPayload(@PathVariable("fillDataId") Long fillDataId);

    /**
     * 回调文件生成结果：success=true 带 fileUrl，success=false 带 errorMsg。
     */
    @PostMapping("/internal/report/{batchNo}/result")
    JsonData<Void> reportResult(@PathVariable("batchNo") String batchNo,
                                @RequestBody ReportResultRequest request);
}
