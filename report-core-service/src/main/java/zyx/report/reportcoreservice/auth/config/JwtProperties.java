package zyx.report.reportcoreservice.auth.config;

import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

/**
 * JWT 配置（Nacos: report-core-service.yaml 的 auth.jwt.*）。
 * 字段给默认值，保证 Nacos 没配或本地单测时也能启动；生产环境务必改掉默认 secret。
 */
@Data
@Component
@ConfigurationProperties(prefix = "auth.jwt")
public class JwtProperties {

    /** HS256 签名密钥，长度至少 32 字节 */
    private String secret = "report-system-jwt-secret-key-change-me-in-prod-2026";

    /** token 有效期（小时） */
    private int expireHours = 12;
}
