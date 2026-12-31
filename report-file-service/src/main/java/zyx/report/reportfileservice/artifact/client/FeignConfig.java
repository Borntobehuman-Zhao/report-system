package zyx.report.reportfileservice.artifact.client;

import feign.Request;
import feign.Retryer;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.util.concurrent.TimeUnit;

/**
 * Feign 全局配置（W5D6）：
 * 1) 显式关闭 Feign 自动重试（Retryer.NEVER_RETRY）——重试语义已经由 outbox + MQ 重试 + 补偿任务承担，
 *    两套重试叠加会放大重复请求；
 * 2) 明确连接/读取超时，避免 core 卡住时把 MQ 消费线程长时间占满。
 */
@Configuration
public class FeignConfig {

    /** 不重试：失败立即抛出，由上层 markFailed + MQ 重试/补偿处理 */
    @Bean
    public Retryer feignRetryer() {
        return Retryer.NEVER_RETRY;
    }

    /** 连接超时 3s、读取超时 5s，避免默认超时过长拖慢 MQ 消费 */
    @Bean
    public Request.Options feignRequestOptions() {
        return new Request.Options(3, TimeUnit.SECONDS, 5, TimeUnit.SECONDS, true);
    }
}
