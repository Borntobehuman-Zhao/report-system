package zyx.report.reportcoreservice.flow.config;

import lombok.RequiredArgsConstructor;
import org.flowable.spring.boot.ProcessEngineConfigurationConfigurer;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import zyx.report.reportcoreservice.flow.listener.FillTaskCompletedListener;

import java.util.List;

/**
 * Flowable 引擎配置（流程引擎相关 Bean 配置）。
 */
@Configuration
@RequiredArgsConstructor
public class FlowableConfig {

    private final FillTaskCompletedListener listener;

    @Bean
    public ProcessEngineConfigurationConfigurer flowableConfigurer() {
        return configurer -> configurer.setEventListeners(List.of(listener));
    }
}
