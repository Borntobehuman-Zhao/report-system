package zyx.report.reportgateway;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.cloud.client.discovery.EnableDiscoveryClient;

/**
 * gateway 启动类：统一入口，基于 Nacos 路由配置把 /core/**、/file/** 转发到对应微服务。
 */
@EnableDiscoveryClient
@SpringBootApplication
public class ReportGatewayApplication {

    public static void main(String[] args) {
        SpringApplication.run(ReportGatewayApplication.class, args);
    }

}
