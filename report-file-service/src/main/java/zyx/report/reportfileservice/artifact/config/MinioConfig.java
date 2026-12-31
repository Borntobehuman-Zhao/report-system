package zyx.report.reportfileservice.artifact.config;

import io.minio.MinioClient;
import lombok.RequiredArgsConstructor;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * MinioClient Bean：endpoint/accessKey/secretKey 来自 Nacos 的 minio.* 配置。
 */
@Configuration
@RequiredArgsConstructor
public class MinioConfig {

    private final MinioProperties minioProperties;

    /**
     * 构建 MinioClient 单例；endpoint/凭证来自 Nacos 配置，由 Spring 注入 MinioProperties。
     */
    @Bean
    public MinioClient minioClient() {
        return MinioClient.builder()
            .endpoint(minioProperties.getEndpoint())
            .credentials(minioProperties.getAccessKey(), minioProperties.getSecretKey())
            .build();
    }
}
