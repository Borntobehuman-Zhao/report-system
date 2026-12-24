package zyx.report.reportcoreservice.outbox.job;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import zyx.report.reportcoreservice.outbox.entity.SysOutbox;
import zyx.report.reportcoreservice.outbox.mapper.SysOutboxMapper;

import java.time.LocalDateTime;
import java.util.List;

@Component
@Slf4j
@RequiredArgsConstructor
public class OutboxRelayJob {

    private final SysOutboxMapper outboxMapper;

    @Scheduled(fixedDelay = 5000)
    public void relay() {
        LocalDateTime now = LocalDateTime.now();
        List<SysOutbox> messages = selectPending(now);
        if (messages.isEmpty()) {
            return;
        }
        int success = 0;
        int fail = 0;
        for (SysOutbox msg : messages) {
            try {
                send(msg);
                int rows = outboxMapper.markSent(msg.getId());
                if (rows == 0) {
                    log.warn("上报任务已经处理 message= {}", msg);
                }
                success++;
            } catch (Exception e) {
                fail++;
                log.warn("发送失败 id={} retryCount={}", msg.getId(), msg.getRetryCount(), e);
                try {
                    int rows = outboxMapper.markFailed(msg.getId(), calcNextRetryTime(msg.getRetryCount(), now));
                    if (rows == 0) {
                        log.warn("标记失败未命中 id={}", msg.getId());
                    }
                } catch (Exception ex) {
                    log.error("标记失败也失败了 id={}", msg.getId(), ex);
                }
            }
        }
        log.info("outbox 中继完成 total={} success={} fail={}", messages.size(), success, fail);
    }

    //查询待上报任务
    private List<SysOutbox> selectPending(LocalDateTime now) {
        return outboxMapper.selectList(new LambdaQueryWrapper<SysOutbox>()
            .eq(SysOutbox::getStatus, 0)
            .le(SysOutbox::getNextRetryTime, now)
            .orderByAsc(SysOutbox::getNextRetryTime)
            .last("limit 100"));
    }

    //上报处理
    private void send(SysOutbox message) {

        log.info("模拟发送 outbox id={} bizKey={} topic={}", message.getId(), message.getBizKey(), message.getTopic());

    }

    //退避策略
    private LocalDateTime calcNextRetryTime(int retryCount, LocalDateTime now) {
        int exponent = Math.min(retryCount, 6);
        long delaySeconds = 5L * (1L << exponent);
        return now.plusSeconds(delaySeconds);
    }
}
