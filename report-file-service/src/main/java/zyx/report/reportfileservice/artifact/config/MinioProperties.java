package zyx.report.reportfileservice.artifact.config;

import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

/**
 * MinIO 配置，绑定 Nacos 中 report-file-service.yaml 的 minio.* 配置。
 */
@Data
@Component
@ConfigurationProperties(prefix = "minio")
public class MinioProperties {
    /** MinIO 服务地址，如 http://127.0.0.1:9000 */
    private String endpoint;
    /** 访问密钥（compose 默认 minioadmin） */
    private String accessKey;
    /** 私钥（compose 默认 minioadmin123） */
    private String secretKey;
    /** 文件桶名，当前为 report-files（compose 启动时自动创建） */
    private String bucket;
}
