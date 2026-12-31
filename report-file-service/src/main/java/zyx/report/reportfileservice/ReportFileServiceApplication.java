package zyx.report.reportfileservice;

import org.mybatis.spring.annotation.MapperScan;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.cloud.client.discovery.EnableDiscoveryClient;
import org.springframework.cloud.openfeign.EnableFeignClients;

/**
 * file-service 启动类：负责生成上报文件（XML + zip）、上传 MinIO，并消费 MQ 消息。
 * @MapperScan 扫描本服务下的 MyBatis-Plus Mapper；@EnableDiscoveryClient 注册到 Nacos；
 * @EnableFeignClients 启用 Feign 客户端（调用 core 的 /internal/** 接口）。
 */
@MapperScan("zyx.report.reportfileservice.**.mapper")
@EnableDiscoveryClient
@EnableFeignClients
@SpringBootApplication
public class ReportFileServiceApplication {

    public static void main(String[] args) {
        SpringApplication.run(ReportFileServiceApplication.class, args);
    }

}
