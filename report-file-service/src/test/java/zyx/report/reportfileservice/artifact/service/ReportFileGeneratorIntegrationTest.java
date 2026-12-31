package zyx.report.reportfileservice.artifact.service;

import io.minio.GetObjectArgs;
import io.minio.MinioClient;
import io.minio.RemoveObjectArgs;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import zyx.report.common.exception.BizException;
import zyx.report.reportfileservice.artifact.config.MinioProperties;
import zyx.report.reportfileservice.artifact.dto.ReportItem;
import zyx.report.reportfileservice.artifact.dto.ReportPayload;
import zyx.report.reportfileservice.artifact.entity.FileArtifact;
import zyx.report.reportfileservice.artifact.enums.FileErrorCode;
import zyx.report.reportfileservice.artifact.generator.XmlBuilder;
import zyx.report.reportfileservice.artifact.generator.ZipBuilder;
import zyx.report.reportfileservice.artifact.mapper.FileArtifactMapper;
import zyx.report.reportfileservice.artifact.storage.MinioFileStorage;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.util.DigestUtils.md5DigestAsHex;

/**
 * W5D5 组件联调测试（真实 MySQL + 真实 MinIO，需要本地 Docker 六容器与 Nacos 配置已就绪）。
 * 默认跳过，避免没有 Docker 的环境跑 mvn test 失败；联调时加 -Dd5.it=true 执行：
 * mvn -o -pl report-file-service -am -Dtest=ReportFileGeneratorIntegrationTest -Dd5.it=true -Dsurefire.failIfNoSpecifiedTests=false test
 */
@SpringBootTest
@EnabledIfSystemProperty(named = "d5.it", matches = "true")
class ReportFileGeneratorIntegrationTest {

    @Autowired
    private ReportFileGenerator reportFileGenerator;
    @Autowired
    private FileArtifactService fileArtifactService;
    @Autowired
    private FileArtifactMapper fileArtifactMapper;
    @Autowired
    private MinioClient minioClient;
    @Autowired
    private MinioProperties minioProperties;

    private ReportPayload payload() {
        ReportItem item = new ReportItem();
        item.setCode("0101");
        item.setValue("1200.00");
        ReportPayload payload = new ReportPayload();
        payload.setTaskName("2026年四季度国资上报");
        payload.setCompanyName("示例企业");
        payload.setPeriod("2026Q4");
        payload.setItems(List.of(item));
        return payload;
    }

    /**
     * 成功链路：插入一条处理中的 file_artifact → 调 Generator 生成上传 → 校验 DB 状态=1、字段齐全，
     * 并直接从 MinIO 下载对象核对内容与 MD5；测试结束清理 DB 记录与 MinIO 对象。
     */
    @Test
    @DisplayName("联调-成功：真实上传 MinIO 并回写 file_artifact status=1")
    void generateAndUploadToRealMinio() throws Exception {
        String batchNo = "RPT_IT_" + System.currentTimeMillis();
        String expectedKey = "report-file/" + batchNo + "/" + batchNo + ".zip";
        FileArtifact claim = new FileArtifact();
        claim.setBatchNo(batchNo);
        claim.setStatus(0);
        fileArtifactMapper.insert(claim);

        try {
            reportFileGenerator.generate(batchNo, payload());

            FileArtifact saved = fileArtifactMapper.selectOne(
                new com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper<FileArtifact>()
                    .eq(FileArtifact::getBatchNo, batchNo));
            assertNotNull(saved);
            assertEquals(1, saved.getStatus());
            assertEquals(expectedKey, saved.getObjectKey());
            assertEquals(batchNo + ".zip", saved.getFileName());
            assertTrue(saved.getFileSize() > 0);
            assertEquals(32, saved.getMd5().length());
            assertNull(saved.getErrorMsg());

            // 从真实 MinIO 读回对象，校验字节数、MD5 以及 zip 内 XML 内容
            byte[] downloaded;
            try (var in = minioClient.getObject(GetObjectArgs.builder()
                .bucket(minioProperties.getBucket()).object(expectedKey).build())) {
                downloaded = in.readAllBytes();
            }
            assertEquals(saved.getFileSize(), downloaded.length);
            assertEquals(saved.getMd5(), md5DigestAsHex(downloaded));
            try (ZipInputStream zip = new ZipInputStream(new ByteArrayInputStream(downloaded), StandardCharsets.UTF_8)) {
                ZipEntry entry = zip.getNextEntry();
                assertEquals(batchNo + ".xml", entry.getName());
                ByteArrayOutputStream out = new ByteArrayOutputStream();
                zip.transferTo(out);
                String xml = out.toString(StandardCharsets.UTF_8);
                assertTrue(xml.contains("<IND_0101>1200.00</IND_0101>"));
            }
        } finally {
            // 清理测试数据，保持联调环境干净
            fileArtifactMapper.delete(new com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper<FileArtifact>()
                .eq(FileArtifact::getBatchNo, batchNo));
            minioClient.removeObject(RemoveObjectArgs.builder()
                .bucket(minioProperties.getBucket()).object(expectedKey).build());
        }
    }

    /**
     * 失败链路：用一个连不上的 MinIO endpoint 构造临时 Generator，验证真实 DB 被回写为 status=2 + error_msg，
     * 并且 Generator 抛出 BizException(FILE_GENERATE_FAILED) 供 MQ 重试。
     */
    @Test
    @DisplayName("联调-失败：MinIO 不可达时回写 status=2 + error_msg 并抛出 BizException")
    void uploadFailureMarksFailedInRealDb() {
        String batchNo = "RPT_IT_FAIL_" + System.currentTimeMillis();
        FileArtifact claim = new FileArtifact();
        claim.setBatchNo(batchNo);
        claim.setStatus(0);
        fileArtifactMapper.insert(claim);

        MinioClient badClient = MinioClient.builder()
            .endpoint("http://127.0.0.1:1")
            .credentials("bad", "bad")
            .build();
        MinioFileStorage badStorage = new MinioFileStorage(badClient, minioProperties);
        ReportFileGenerator badGenerator = new ReportFileGenerator(
            new XmlBuilder(), new ZipBuilder(), badStorage, fileArtifactService);

        try {
            BizException ex = assertThrows(BizException.class, () -> badGenerator.generate(batchNo, payload()));
            assertEquals(FileErrorCode.FILE_GENERATE_FAILED, ex.getErrorCode());

            FileArtifact saved = fileArtifactMapper.selectOne(
                new com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper<FileArtifact>()
                    .eq(FileArtifact::getBatchNo, batchNo));
            assertNotNull(saved);
            assertEquals(2, saved.getStatus());
            assertNotNull(saved.getErrorMsg());
            assertTrue(saved.getErrorMsg().contains("上传 MinIO 失败"));
            assertTrue(saved.getErrorMsg().length() <= 512);
        } finally {
            fileArtifactMapper.delete(new com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper<FileArtifact>()
                .eq(FileArtifact::getBatchNo, batchNo));
        }
    }
}
