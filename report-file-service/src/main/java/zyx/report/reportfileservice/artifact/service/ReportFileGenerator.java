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

@Component
@RequiredArgsConstructor
@Slf4j
public class ReportFileGenerator {

    private final XmlBuilder xmlBuilder;
    private final ZipBuilder zipBuilder;
    private final FileStorage fileStorage;
    private final FileArtifactService fileArtifactService;

    public void generate(String batchNo, ReportPayload payload) {
        if (batchNo == null || batchNo.isBlank()) {
            throw new IllegalArgumentException("数据异常 batch = 空");
        }
        try {
            String xml = xmlBuilder.build(batchNo, payload);
            String fileName = batchNo + ".zip";
            String entryName = batchNo + ".xml";
            byte[] zipBytes = zipBuilder.zip(entryName, xml);
            long fileSize = zipBytes.length;
            String md5 = calcMd5Hex(zipBytes);
            String objectKey = buildObjectKey(batchNo);
            String storedKey = fileStorage.upload(objectKey, zipBytes, "application/zip");
            boolean ok = fileArtifactService.markSuccess(batchNo, storedKey, fileName, fileSize, md5);
            if (!ok) {
                log.warn("说明记录被接管/已终态 batchNo = {}", batchNo);
            }
        } catch (Exception e) {
            log.error("文件生成失败 batchNo={}", batchNo, e);
            try {
                fileArtifactService.markFailed(batchNo, e.getMessage());
            } catch (Exception ex) {
                log.error("标记失败也失败 batchNo={}", batchNo, ex);
            }
            throw new BizException(FileErrorCode.FILE_GENERATE_FAILED, "文件生成失败 batchNo=" + batchNo, e);
        }
    }

    private String buildObjectKey(String batchNo) {
        return "report-file/" + batchNo + "/" + batchNo + ".zip";
    }

    private String calcMd5Hex(byte[] content) {
        return DigestUtils.md5DigestAsHex(content); // Spring 自带，返回 32 位小写 hex
    }

}
