package zyx.report.reportfileservice.artifact.consumer;


import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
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
import zyx.report.reportfileservice.artifact.enums.FileStatus;
import zyx.report.reportfileservice.artifact.mapper.FileArtifactMapper;

import java.time.LocalDateTime;

/**
 * report-file-generate 主题消费者（W5D3）：
 * 1) 解析消息里的 batchNo/fillDataId；
 * 2) 幂等认领 file_artifact（uk_batch_no 唯一索引 + 状态机 CAS，防止重复生成/并发消费）；
 * 3) 认领成功后的实际文件生成在 W5D5/D6 接入（当前只打日志）。
 * <p>
 * MQ 消费语义：onMessage 正常返回 = ACK；抛异常 = 稍后重投（maxReconsumeTimes=3，超过进死信队列）。
 */
@Component
@Slf4j
@RequiredArgsConstructor
@RocketMQMessageListener(topic = "report-file-generate", consumerGroup = "report-file-consumer", consumeMode = ConsumeMode.CONCURRENTLY, maxReconsumeTimes = 3)
public class ReportFileConsumer implements RocketMQListener<String> {

    /**
     * 处理中超时阈值：超过后允许被重投/其他消费者 CAS 接管，与 core 侧补偿口径一致（5 分钟）
     */
    private static final long CLAIM_TIMEOUT_MINUTES = 5L;
    private final FileArtifactMapper fileArtifactMapper;
    private final ObjectMapper objectMapper;

    /**
     * MQ 入口：解析 JSON 消息（失败抛 RuntimeException 让消息重试/进 DLQ 留证据），
     * 认领成功后只打日志；未抢到认领权（已成功或别人正在处理）直接 return ACK。
     */
    @Override
    public void onMessage(String message) {
        String batchNo;
        Long fillDataId;
        try {
            JsonNode node = objectMapper.readTree(message);
            batchNo = node.path("batchNo").asText(null);
            fillDataId = node.path("fillDataId").asLong();
        } catch (Exception e) {
            throw new RuntimeException("report-file-generate 消息解析失败 message=" + message, e);
        }
        if (batchNo == null || batchNo.isBlank()) {
            throw new RuntimeException("report-file-generate 消息缺少 batchNo message=" + message);
        }
        // 2. 幂等认领：没抢到就直接 ACK（已有终态或别人在正常处理）
        if (!claim(batchNo)) {
            log.info("认领未命中，跳过 batchNo={}", batchNo);
            return;
        }
        // 3. W5D3 先只打日志；生成 XML/Zip、上传 MinIO、回写与回调 core 在 W5D4
        log.info("认领成功 batchNo={} fillDataId={}（生成 XML/Zip 在 W5D4）", batchNo, fillDataId);
    }


    /**
     * 幂等认领核心：先尝试插入一条处理中(0) 的记录，靠唯一索引 uk_batch_no 挡住并发；
     * 插入冲突（DuplicateKeyException）说明已有记录，回查后按已有状态决定：跳过、接管还是重试。
     */
    private boolean claim(String batchNo) {
        FileArtifact claim = new FileArtifact();
        claim.setBatchNo(batchNo);
        claim.setStatus(FileStatus.PROCESSING.getCode());
        try {
            fileArtifactMapper.insert(claim);
            return true;
        } catch (DuplicateKeyException e) {
            return claimExisting(batchNo);
        }
    }

    /**
     * 认领冲突后的分支处理：
     * SUCCESS → 已生成过，return false（ACK 跳过）；
     * FAILED → 失败终态，CAS 重新认领回处理中；
     * PROCESSING → 超时(5 分钟)则 CAS 接管，未超时抛异常触发 MQ 重试。
     */
    private boolean claimExisting(String batchNo) {
        FileArtifact existing = fileArtifactMapper.selectOne(
            new LambdaQueryWrapper<FileArtifact>().eq(FileArtifact::getBatchNo, batchNo));
        if (existing == null) {
            log.warn("认领冲突但回查不到记录 batchNo={}", batchNo);
            return false;
        }
        FileStatus status = FileStatus.of(existing.getStatus());
        if (status == null) {
            log.warn("file_artifact 状态非法 batchNo={} status={}", batchNo, existing.getStatus());
            return false;
        }
        return switch (status) {
            case SUCCESS -> false;                              // 已生成过，重复消息直接 ACK
            case FAILED -> reclaimFailed(batchNo);              // 失败终态 → CAS 抢回处理中
            case PROCESSING -> takeOverIfStale(batchNo, existing);
        };
    }

    /**
     * status=0：超时则 CAS 接管，未超时抛异常触发重试
     */
    private boolean takeOverIfStale(String batchNo, FileArtifact existing) {
        LocalDateTime updateTime = existing.getUpdateTime();
        LocalDateTime threshold = LocalDateTime.now().minusMinutes(CLAIM_TIMEOUT_MINUTES);
        if (updateTime == null || !updateTime.isBefore(threshold)) {
            throw new IllegalStateException("批次正在处理中，稍后重试 batchNo=" + batchNo);
        }
        boolean taken = fileArtifactMapper.refreshStale(batchNo, threshold) == 1;
        if (taken) {
            log.warn("超时接管成功 batchNo={} 旧 updateTime={}", batchNo, updateTime);
        } else {
            log.info("超时接管未命中（被别人抢先接管）batchNo={}", batchNo);
        }
        return taken;
    }

    /**
     * status=2：CAS 把失败记录抢回处理中
     */
    private boolean reclaimFailed(String batchNo) {
        int rows = fileArtifactMapper.update(new LambdaUpdateWrapper<FileArtifact>()
            .set(FileArtifact::getStatus, FileStatus.PROCESSING.getCode())
            .set(FileArtifact::getUpdateTime, LocalDateTime.now())
            .eq(FileArtifact::getBatchNo, batchNo)
            .eq(FileArtifact::getStatus, FileStatus.FAILED.getCode()));
        if (rows == 1) {
            log.warn("失败批次重新认领成功 batchNo={}", batchNo);
        } else {
            log.info("失败批次重新认领未命中（已被别人抢走）batchNo={}", batchNo);
        }
        return rows == 1;
    }
}
