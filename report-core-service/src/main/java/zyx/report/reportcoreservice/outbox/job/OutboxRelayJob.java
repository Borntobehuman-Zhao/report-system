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

/**
 * Outbox 中继任务（W4D4/W5D2）：
 * 每 5s 扫描 sys_outbox 待发送记录（status=0 且 next_retry_time<=now，最多 100 条），
 * 用 RocketMQTemplate 同步发送到 topic（超时 3000ms），成功后 CAS 标记 status=1；
 * 临时失败 markFailed 做指数退避（5s*2^n，封顶 320s）；脏数据校验不通过则 markDead 置 status=2 不再重试。
 */
@Component
@Slf4j
@RequiredArgsConstructor
public class OutboxRelayJob {

    private static final long SEND_TIMEOUT_MS = 3000L;
    private static final int MAX_TOPIC_LENGTH = 127;
    private static final int MAX_PAYLOAD_BYTES = 4 * 1024 * 1024;

    private final SysOutboxMapper outboxMapper;
    private final RocketMQTemplate rocketMQTemplate;


    /**
     * 中继入口：每轮独立处理，单条消息异常不影响同批其他消息。
     * 先用 validate 把永久脏数据和临时发送失败分开：脏数据 markDead，发送异常 markFailed 退避。
     */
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

    /**
     * 真正发送 MQ：用 MessageBuilder 构造带 KEYS=bizKey 的 Spring Message，
     * 调 RocketMQTemplate.syncSend(topic, message, 3000ms) 同步发送；非 SEND_OK 也按失败处理。
     * 注意：这里假设消息已通过 validate 校验，不重复做空值判断。
     */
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

    /**
     * 脏数据校验：返回 null 表示合法，否则返回错误原因（由调用方 markDead）。
     * 校验 topic/payload/bizKey 非空、topic 长度与合法字符集（RocketMQ topic 只允许字母数字和 _ - % |）、payload 不超过 4MB。
     */
    private String validate(SysOutbox msg) {
        if (msg.getTopic() == null || msg.getTopic().isBlank()) return "topic 为空";
        if (msg.getTopic().length() > MAX_TOPIC_LENGTH) return "topic 过长";
        if (msg.getPayload() == null || msg.getPayload().isBlank()) return "payload 为空";
        if (msg.getPayload().getBytes(UTF_8).length > MAX_PAYLOAD_BYTES) return "payload 超过 4MB";
        if (msg.getBizKey() == null || msg.getBizKey().isBlank()) return "bizKey 为空";
        if (!msg.getTopic().matches("[%|a-zA-Z0-9_-]+")) return "topic 含非法字符";
        return null;
    }

    /**
     * 永久失败（脏数据）处理：记录 ERROR 日志并 CAS 把 outbox 标记为废弃(status=2)，不再被扫描重试。
     * 数据库更新失败只记录日志，不影响后续消息处理。
     */
    private void markDead(SysOutbox msg, String reason) {
        log.error("outbox 数据非法，标记废弃 id={} bizKey={} reason={}", msg.getId(), msg.getBizKey(), reason);
        try {
            int rows = outboxMapper.markDead(msg.getId());
            if (rows == 0) log.warn("标记废弃未命中 id={}", msg.getId());
        } catch (Exception ex) {
            log.error("标记废弃也失败了 id={}", msg.getId(), ex);
        }
    }

    /**
     * 临时失败处理：记录 WARN 日志并 CAS 增加 retry_count、推后 next_retry_time（指数退避）。
     */
    private void markFailed(SysOutbox msg, Exception e, LocalDateTime now) {
        log.warn("发送失败 id={} retryCount={}", msg.getId(), msg.getRetryCount(), e);
        try {
            int rows = outboxMapper.markFailed(msg.getId(), calcNextRetryTime(msg.getRetryCount(), now));
            if (rows == 0) log.warn("标记失败未命中 id={}", msg.getId());
        } catch (Exception ex) {
            log.error("标记失败也失败了 id={}", msg.getId(), ex);
        }
    }

    /**
     * 指数退避：5s * 2^retryCount，retryCount 最大按 6 计算（封顶 320s），避免无限增长。
     */
    //退避策略
    private LocalDateTime calcNextRetryTime(int retryCount, LocalDateTime now) {
        int exponent = Math.min(retryCount, 6);
        long delaySeconds = 5L * (1L << exponent);
        return now.plusSeconds(delaySeconds);
    }
}
