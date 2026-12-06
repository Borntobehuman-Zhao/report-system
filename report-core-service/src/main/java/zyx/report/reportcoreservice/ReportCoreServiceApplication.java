package zyx.report.reportcoreservice;

import org.mybatis.spring.annotation.MapperScan;
import org.mybatis.spring.annotation.MapperScans;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.cloud.client.discovery.EnableDiscoveryClient;


@MapperScan("zyx.report.reportcoreservice.**.mapper")
@EnableDiscoveryClient
@SpringBootApplication
public class ReportCoreServiceApplication {

    public static void main(String[] args) {
        SpringApplication.run(ReportCoreServiceApplication.class, args);
    }

}
