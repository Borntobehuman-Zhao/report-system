package zyx.report.reportfileservice.artifact.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import zyx.report.common.exception.BizException;
import zyx.report.common.result.JsonData;
import zyx.report.reportfileservice.artifact.client.CoreReportClient;
import zyx.report.reportfileservice.artifact.dto.ReportPayload;
import zyx.report.reportfileservice.artifact.dto.ReportResultRequest;
import zyx.report.reportfileservice.artifact.entity.FileArtifact;
import zyx.report.reportfileservice.artifact.enums.FileErrorCode;
import zyx.report.reportfileservice.artifact.enums.FileStatus;
import zyx.report.reportfileservice.artifact.mapper.FileArtifactMapper;

/**
 * 文件生成业务编排（W5D6）：在 D5 ReportFileGenerator 基础上接入 Feign。
 * 完整链路：Feign 回查 core payload → 生成/上传/回写 file_artifact（ReportFileGenerator）→ Feign 回调 core 改上报状态。
 * <p>
 * 回调失败的处理：
 * - 生成失败：Generator 已 markFailed，这里再通知 core 失败（0→2、4→6），然后重抛触发 MQ 重试/进 DLQ；
 *   若 core 回调本身失败只记日志，不掩盖原始异常，core 侧有补偿任务兜底。
 * - 成功但回调 core 失败：file_artifact 已是成功态，不能重做；抛异常让 MQ 重投，Consumer 看到 SUCCESS
 *   会调用 retrySuccessCallback 补发回调（core 回调接口幂等），直到回调成功才 ACK。
 */
@Service
@RequiredArgsConstructor
@Slf4j
public class ReportFileProcessor {

    private final CoreReportClient coreReportClient;
    private final ReportFileGenerator reportFileGenerator;
    private final FileArtifactService fileArtifactService;
    private final FileArtifactMapper fileArtifactMapper;

    /**
     * 消费认领成功后的完整处理入口。
     */
    public void process(String batchNo, Long fillDataId) {
        ReportPayload payload;
        try {
            payload = fetchPayload(fillDataId);
        } catch (Exception e) {
            // 回查 payload 失败：认领记录还停在处理中，先 markFailed，再通知 core 失败并重抛
            String msg = errorMessage(e);
            log.error("回查上报数据失败 batchNo={} fillDataId={}", batchNo, fillDataId, e);
            fileArtifactService.markFailed(batchNo, msg);
            notifyCoreFailureQuietly(batchNo, msg);
            throw e instanceof BizException be ? be
                : new BizException(FileErrorCode.PAYLOAD_QUERY_FAILED, "回查 payload 失败 batchNo=" + batchNo, e);
        }

        try {
            // 生成 XML/Zip、上传 MinIO、短事务回写 file_artifact(status=1)，失败时 Generator 内部已 markFailed 并抛异常
            reportFileGenerator.generate(batchNo, payload);
        } catch (Exception e) {
            // 生成/上传失败：通知 core 失败（0→2、4→6），再重抛让 MQ 重试；回调失败只记日志
            notifyCoreFailureQuietly(batchNo, errorMessage(e));
            throw e instanceof BizException be ? be
                : new BizException(FileErrorCode.FILE_GENERATE_FAILED, "文件生成失败 batchNo=" + batchNo, e);
        }

        // 生成成功：从 file_artifact 取回 objectKey，回调 core 成功（0→1、4→5）
        FileArtifact artifact = selectArtifact(batchNo);
        if (artifact == null || artifact.getObjectKey() == null || artifact.getObjectKey().isBlank()) {
            BizException ex = new BizException(FileErrorCode.CALLBACK_FAILED,
                "生成成功但查不到 objectKey batchNo=" + batchNo);
            log.error("生成成功但查不到 objectKey batchNo={}", batchNo);
            notifyCoreFailureQuietly(batchNo, ex.getMessage());
            throw ex;
        }
        notifyCoreSuccess(batchNo, artifact.getObjectKey());
    }

    /**
     * 重复消息场景：file_artifact 已是 SUCCESS，说明文件已生成上传，只是上次回调 core 失败/未完成；
     * 这里补发成功回调，回调失败继续抛异常让 MQ 重投。core 回调接口幂等，重复回调安全。
     */
    public void retrySuccessCallback(String batchNo) {
        FileArtifact artifact = selectArtifact(batchNo);
        if (artifact == null || FileStatus.of(artifact.getStatus()) != FileStatus.SUCCESS
            || artifact.getObjectKey() == null || artifact.getObjectKey().isBlank()) {
            log.info("无需补发成功回调 batchNo={}", batchNo);
            return;
        }
        notifyCoreSuccess(batchNo, artifact.getObjectKey());
    }

    /**
     * Feign 回查 core 的 payload，校验返回码与 data 非空；任何异常统一包装为 PAYLOAD_QUERY_FAILED。
     */
    private ReportPayload fetchPayload(Long fillDataId) {
        JsonData<ReportPayload> resp;
        try {
            resp = coreReportClient.getPayload(fillDataId);
        } catch (Exception e) {
            throw new BizException(FileErrorCode.PAYLOAD_QUERY_FAILED,
                "回查 payload 异常 fillDataId=" + fillDataId, e);
        }
        if (resp == null || !Integer.valueOf(0).equals(resp.getCode()) || resp.getData() == null) {
            throw new BizException(FileErrorCode.PAYLOAD_QUERY_FAILED,
                "回查 payload 失败 fillDataId=" + fillDataId + " resp=" + resp);
        }
        return resp.getData();
    }

    /**
     * 回调 core 成功；非 0 返回码或网络异常都抛 CALLBACK_FAILED，让 MQ 重投后补发回调。
     */
    private void notifyCoreSuccess(String batchNo, String fileUrl) {
        JsonData<Void> resp;
        try {
            resp = coreReportClient.reportResult(batchNo, ReportResultRequest.success(fileUrl));
        } catch (Exception e) {
            throw new BizException(FileErrorCode.CALLBACK_FAILED, "回调 core 成功失败 batchNo=" + batchNo, e);
        }
        if (resp == null || !Integer.valueOf(0).equals(resp.getCode())) {
            throw new BizException(FileErrorCode.CALLBACK_FAILED,
                "回调 core 成功失败 batchNo=" + batchNo + " resp=" + resp);
        }
        log.info("回调 core 成功 batchNo={} fileUrl={}", batchNo, fileUrl);
    }

    /**
     * 回调 core 失败：尽力而为，失败只记录日志（不能掩盖原始异常）；core 侧超时补偿会兜底。
     */
    private void notifyCoreFailureQuietly(String batchNo, String errorMsg) {
        try {
            JsonData<Void> resp = coreReportClient.reportResult(batchNo, ReportResultRequest.failure(errorMsg));
            if (resp == null || !Integer.valueOf(0).equals(resp.getCode())) {
                log.error("回调 core 失败未成功 batchNo={} resp={}", batchNo, resp);
            } else {
                log.info("回调 core 失败已记录 batchNo={} errorMsg={}", batchNo, errorMsg);
            }
        } catch (Exception e) {
            log.error("回调 core 失败异常 batchNo={}", batchNo, e);
        }
    }

    private FileArtifact selectArtifact(String batchNo) {
        return fileArtifactMapper.selectOne(
            new LambdaQueryWrapper<FileArtifact>().eq(FileArtifact::getBatchNo, batchNo));
    }

    /**
     * 取异常根因文案作为 error_msg，空值兜底，超过 512 字符截断（与数据库字段一致）。
     */
    private String errorMessage(Exception e) {
        Throwable root = e;
        while (root.getCause() != null && root.getCause() != root) {
            root = root.getCause();
        }
        String msg = root.getMessage();
        if (msg == null || msg.isBlank()) {
            msg = e.getMessage();
        }
        if (msg == null || msg.isBlank()) {
            msg = "文件生成失败";
        }
        msg = msg.trim();
        return msg.length() <= 512 ? msg : msg.substring(0, 512);
    }
}
