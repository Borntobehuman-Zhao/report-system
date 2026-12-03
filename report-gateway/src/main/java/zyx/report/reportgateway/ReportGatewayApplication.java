package zyx.report.reportgateway;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.cloud.client.discovery.EnableDiscoveryClient;

@EnableDiscoveryClient
@SpringBootApplication
public class ReportGatewayApplication {

    public static void main(String[] args) {
        SpringApplication.run(ReportGatewayApplication.class, args);
    }

}
