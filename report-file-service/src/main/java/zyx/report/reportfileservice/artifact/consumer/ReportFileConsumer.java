package zyx.report.reportfileservice.artifact.consumer;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.apache.rocketmq.spring.annotation.ConsumeMode;
import org.apache.rocketmq.spring.annotation.RocketMQMessageListener;
import org.apache.rocketmq.spring.core.RocketMQListener;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Component;
import zyx.report.reportfileservice.artifact.entity.FileArtifact;
import zyx.report.reportfileservice.artifact.mapper.FileArtifactMapper;

import java.time.LocalDateTime;

@Component
@Slf4j
@RequiredArgsConstructor
@RocketMQMessageListener(
    topic = "report-file-generate",
    consumerGroup = "report-file-consumer",
    consumeMode = ConsumeMode.CONCURRENTLY,
    maxReconsumeTimes = 3
)
public class ReportFileConsumer implements RocketMQListener<String> {

    /** 处理中超时阈值：超过后允许被重投/其他消费者 CAS 接管，与 core 侧补偿口径一致（5 分钟） */
    private static final long CLAIM_TIMEOUT_MINUTES = 5L;

    private static final int STATUS_PROCESSING = 0;
    private static final int STATUS_SUCCESS = 1;
    private static final int STATUS_FAILED = 2;

    private final FileArtifactMapper fileArtifactMapper;
    private final ObjectMapper objectMapper;

    @Override
    public void onMessage(String message) {
        String batchNo = parseBatchNo(message);
        if (batchNo == null) {
            // 脏消息重投也没用，直接 ACK 丢弃，只留 ERROR 日志
            log.error("report-file-generate 消息非法或解析失败，丢弃 message={}", message);
            return;
        }
        if (!claim(batchNo)) {
            log.info("file 认领未命中，跳过 batchNo={}", batchNo);
            return;
        }
        // W5D3 先只做幂等认领并打日志；拉 payload、XmlBuilder、ZipOutputStream、上传 MinIO、回写与回调在 D4 续写
        log.info("file 认领成功，开始处理 batchNo={}", batchNo);
    }

    /**
     * 幂等认领：靠 file_artifact.uk_batch_no 唯一索引抢占，插入成功即为处理中(status=0)的持有者。
     * <p>
     * 返回 true  —— 本次消费者获得该 batchNo 的处理权，应继续往下做外部操作；
     * 返回 false —— 已有终态结果或已被别人接管，直接 ACK，不重复处理；
     * 抛异常     —— 处理中且未超时，交给 MQ 重投（RECONSUME_LATER）。
     */
    private boolean claim(String batchNo) {
        FileArtifact claim = new FileArtifact();
        claim.setBatchNo(batchNo);
        claim.setStatus(STATUS_PROCESSING);
        try {
            fileArtifactMapper.insert(claim);
            return true;
        } catch (DuplicateKeyException e) {
            FileArtifact existing = fileArtifactMapper.selectOne(
                new LambdaQueryWrapper<FileArtifact>().eq(FileArtifact::getBatchNo, batchNo));
            if (existing == null) {
                // 极端情况：冲突后回查不到（记录被清理），这次当未抢到，重投时再认领
                log.warn("file 认领冲突但回查不到记录 batchNo={}", batchNo);
                return false;
            }
            Integer status = existing.getStatus();
            if (status != null && status == STATUS_SUCCESS) {
                log.info("file 已生成成功，重复消息直接 ACK batchNo={}", batchNo);
                return false;
            }
            if (status != null && status == STATUS_FAILED) {
                log.warn("file 已是失败终态，重复消息不再处理 batchNo={} errorMsg={}", batchNo, existing.getErrorMsg());
                return false;
            }
            LocalDateTime updateTime = existing.getUpdateTime();
            LocalDateTime threshold = LocalDateTime.now().minusMinutes(CLAIM_TIMEOUT_MINUTES);
            if (updateTime != null && updateTime.isBefore(threshold)) {
                // CAS 接管：只有 update_time 仍小于阈值才刷得动，影响 1 行才算抢到
                int rows = fileArtifactMapper.refreshStale(batchNo, threshold);
                if (rows > 0) {
                    log.warn("file 认领超时接管成功 batchNo={} 旧 updateTime={}", batchNo, updateTime);
                    return true;
                }
                log.info("file 超时接管未命中（已被其他消费者接管）batchNo={}", batchNo);
                return false;
            }
            throw new IllegalStateException("批次正在处理中，稍后重试 batchNo=" + batchNo);
        }
    }

    private String parseBatchNo(String message) {
        if (message == null || message.isBlank()) {
            return null;
        }
        try {
            JsonNode node = objectMapper.readTree(message);
            String batchNo = node.path("batchNo").asText(null);
            if (batchNo == null || batchNo.isBlank()) {
                return null;
            }
            return batchNo;
        } catch (Exception e) {
            log.error("解析 report-file-generate 消息失败 message={}", message, e);
            return null;
        }
    }
}
