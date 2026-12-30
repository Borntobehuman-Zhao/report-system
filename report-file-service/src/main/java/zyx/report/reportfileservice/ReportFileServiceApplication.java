package zyx.report.reportfileservice;

import org.mybatis.spring.annotation.MapperScan;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.cloud.client.discovery.EnableDiscoveryClient;

@MapperScan("zyx.report.reportfileservice.**.mapper")
@EnableDiscoveryClient
@SpringBootApplication
public class ReportFileServiceApplication {

    public static void main(String[] args) {
        SpringApplication.run(ReportFileServiceApplication.class, args);
    }

}
