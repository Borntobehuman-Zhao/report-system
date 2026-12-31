package zyx.report.reportfileservice.artifact.service;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;
import org.springframework.util.DigestUtils;
import zyx.report.common.exception.BizException;
import zyx.report.reportfileservice.artifact.dto.ReportPayload;
import zyx.report.reportfileservice.artifact.enums.FileErrorCode;
import zyx.report.reportfileservice.artifact.generator.XmlBuilder;
import zyx.report.reportfileservice.artifact.generator.ZipBuilder;
import zyx.report.reportfileservice.artifact.storage.FileStorage;

/**
 * 文件生成编排器（W5D5）：
 * payload → XmlBuilder 生成 XML → ZipBuilder 打成 zip → 上传 MinIO → 短事务回写 file_artifact 成功。
 * <p>
 * 失败处理：任意步骤抛异常都先调用 markFailed 把 file_artifact 置为失败(2)并记录 error_msg，
 * 然后重新抛出业务异常，让 MQ 消费者感知失败并触发重试（3 次后进 DLQ）。
 * 这里故意不加 @Transactional：外部 IO 不能包在数据库事务里，只有 FileArtifactService 的回写是短事务。
 * 注意：D5 尚未接 Feign 与 Consumer，D6 会把 payload 获取和回调 core 接到这里。
 */
@Component
@RequiredArgsConstructor
@Slf4j
public class ReportFileGenerator {

    private final XmlBuilder xmlBuilder;
    private final ZipBuilder zipBuilder;
    private final FileStorage fileStorage;
    private final FileArtifactService fileArtifactService;

    /**
     * 生成并上传一个批次的 zip 文件，成功后回写 file_artifact。
     *
     * @param batchNo 上报批次号，决定文件名/zip entry 名/MinIO objectKey
     * @param payload 报表数据（D6 由 core 的内部接口提供）
     * @throws BizException 生成/上传/回写任一步失败，cause 为原始异常
     */
    public void generate(String batchNo, ReportPayload payload) {
        if (batchNo == null || batchNo.isBlank()) {
            throw new IllegalArgumentException("数据异常 batch = 空");
        }
        try {
            // 1. 生成 XML 字符串（StAX 自动转义，标签名做 IND_ 前缀）
            String xml = xmlBuilder.build(batchNo, payload);
            String fileName = batchNo + ".zip";
            String entryName = batchNo + ".xml";
            // 2. 打成 zip 字节数组；文件大小和 MD5 直接基于最终上传的 zip 字节计算
            byte[] zipBytes = zipBuilder.zip(entryName, xml);
            long fileSize = zipBytes.length;
            String md5 = calcMd5Hex(zipBytes);
            // 3. objectKey 固定用 batchNo 拼，重试覆盖同一对象，天然幂等、不产生孤儿文件
            String objectKey = buildObjectKey(batchNo);
            String storedKey = fileStorage.upload(objectKey, zipBytes, "application/zip");
            // 4. 短事务回写成功；返回 false 说明记录已被别人接管/已终态，只告警不抛异常
            boolean ok = fileArtifactService.markSuccess(batchNo, storedKey, fileName, fileSize, md5);
            if (!ok) {
                log.warn("说明记录被接管/已终态 batchNo = {}", batchNo);
            }
        } catch (Exception e) {
            log.error("文件生成失败 batchNo={}", batchNo, e);
            try {
                // 先标记失败状态，再抛出异常触发 MQ 重试；error_msg 的兜底/截断由 Service 负责
                fileArtifactService.markFailed(batchNo, e.getMessage());
            } catch (Exception ex) {
                // 补偿动作本身也可能失败（如数据库不可用），记录日志但不能掩盖原始异常
                log.error("标记失败也失败 batchNo={}", batchNo, ex);
            }
            throw new BizException(FileErrorCode.FILE_GENERATE_FAILED, "文件生成失败 batchNo=" + batchNo, e);
        }
    }

    /**
     * MinIO 对象键：report-file/{batchNo}/{batchNo}.zip。
     * 用 batchNo 做路径前缀的原因：同批次重试覆盖同一对象、按批次定位/清理都方便。
     */
    private String buildObjectKey(String batchNo) {
        return "report-file/" + batchNo + "/" + batchNo + ".zip";
    }

    /**
     * 计算 zip 字节的 MD5（32 位小写十六进制），用于写入 file_artifact.md5 供下游校验文件完整性。
     */
    private String calcMd5Hex(byte[] content) {
        return DigestUtils.md5DigestAsHex(content); // Spring 自带，返回 32 位小写 hex
    }

}
