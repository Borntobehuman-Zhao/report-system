package zyx.report.reportcoreservice.outbox.job;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.apache.rocketmq.client.producer.SendResult;
import org.apache.rocketmq.client.producer.SendStatus;
import org.apache.rocketmq.spring.core.RocketMQTemplate;
import org.apache.rocketmq.spring.support.RocketMQHeaders;
import org.springframework.messaging.Message;
import org.springframework.messaging.support.MessageBuilder;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import zyx.report.reportcoreservice.outbox.entity.SysOutbox;
import zyx.report.reportcoreservice.outbox.mapper.SysOutboxMapper;

import java.time.LocalDateTime;
import java.util.List;

import static java.nio.charset.StandardCharsets.UTF_8;

@Component
@Slf4j
@RequiredArgsConstructor
public class OutboxRelayJob {

    private static final long SEND_TIMEOUT_MS = 3000L;
    private static final int MAX_TOPIC_LENGTH = 127;
    private static final int MAX_PAYLOAD_BYTES = 4 * 1024 * 1024;

    private final SysOutboxMapper outboxMapper;
    private final RocketMQTemplate rocketMQTemplate;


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
            String invalidReason = validate(msg);
            if (invalidReason != null) {
                fail++;
                markDead(msg, invalidReason);
                continue;
            }
            try {
                send(msg);
                int rows = outboxMapper.markSent(msg.getId());
                if (rows == 0) {
                    log.warn("上报任务已经处理 message= {}", msg);
                }
                success++;
            } catch (Exception e) {
                fail++;
                markFailed(msg, e, now);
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
        String topic = message.getTopic();
        String payload = message.getPayload();
        Message<String> mqMessage = MessageBuilder
            .withPayload(payload)
            .setHeader(RocketMQHeaders.KEYS, message.getBizKey())
            .build();
        SendResult result = rocketMQTemplate.syncSend(topic, mqMessage, SEND_TIMEOUT_MS);
        if (result == null || result.getSendStatus() != SendStatus.SEND_OK) {
            throw new IllegalStateException("RocketMQ 发送未成功 id=" + message.getId()
                + " status=" + (result == null ? "null" : result.getSendStatus()));
        }
    }

    private String validate(SysOutbox msg) {
        if (msg.getTopic() == null || msg.getTopic().isBlank()) return "topic 为空";
        if (msg.getTopic().length() > MAX_TOPIC_LENGTH) return "topic 过长";
        if (msg.getPayload() == null || msg.getPayload().isBlank()) return "payload 为空";
        if (msg.getPayload().getBytes(UTF_8).length > MAX_PAYLOAD_BYTES) return "payload 超过 4MB";
        if (msg.getBizKey() == null || msg.getBizKey().isBlank()) return "bizKey 为空";
        if (!msg.getTopic().matches("[%|a-zA-Z0-9_-]+")) return "topic 含非法字符";
        return null;
    }

    private void markDead(SysOutbox msg, String reason) {
        log.error("outbox 数据非法，标记废弃 id={} bizKey={} reason={}", msg.getId(), msg.getBizKey(), reason);
        try {
            int rows = outboxMapper.markDead(msg.getId());
            if (rows == 0) log.warn("标记废弃未命中 id={}", msg.getId());
        } catch (Exception ex) {
            log.error("标记废弃也失败了 id={}", msg.getId(), ex);
        }
    }

    private void markFailed(SysOutbox msg, Exception e, LocalDateTime now) {
        log.warn("发送失败 id={} retryCount={}", msg.getId(), msg.getRetryCount(), e);
        try {
            int rows = outboxMapper.markFailed(msg.getId(), calcNextRetryTime(msg.getRetryCount(), now));
            if (rows == 0) log.warn("标记失败未命中 id={}", msg.getId());
        } catch (Exception ex) {
            log.error("标记失败也失败了 id={}", msg.getId(), ex);
        }
    }

    //退避策略
    private LocalDateTime calcNextRetryTime(int retryCount, LocalDateTime now) {
        int exponent = Math.min(retryCount, 6);
        long delaySeconds = 5L * (1L << exponent);
        return now.plusSeconds(delaySeconds);
    }
}
