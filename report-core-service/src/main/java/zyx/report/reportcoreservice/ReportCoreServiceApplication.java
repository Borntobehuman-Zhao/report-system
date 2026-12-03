package zyx.report.reportcoreservice;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.cloud.client.discovery.EnableDiscoveryClient;

@EnableDiscoveryClient
@SpringBootApplication
public class ReportCoreServiceApplication {

    public static void main(String[] args) {
        SpringApplication.run(ReportCoreServiceApplication.class, args);
    }

}
