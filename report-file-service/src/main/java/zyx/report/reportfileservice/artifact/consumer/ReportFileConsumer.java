package zyx.report.reportfileservice.artifact.consumer;


import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.apache.rocketmq.spring.annotation.ConsumeMode;
import org.apache.rocketmq.spring.annotation.RocketMQMessageListener;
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
public class ReportFileConsumer {

    private final FileArtifactMapper fileArtifactMapper;
    private final ObjectMapper objectMapper;

    public void onMessage(String message) {

    }

    private boolean claim(String batchNo) {
        FileArtifact fileArtifact = new FileArtifact();
        fileArtifact.setBatchNo(batchNo);
        fileArtifact.setStatus(0);
        try {
            fileArtifactMapper.insert(fileArtifact);
        } catch (DuplicateKeyException e) {
            FileArtifact fileArtifact1 = fileArtifactMapper.selectOne(new LambdaUpdateWrapper<FileArtifact>().eq(FileArtifact::getBatchNo, batchNo));
            Integer status = fileArtifact1.getStatus();
            if (status.equals(1)) {
                return false;
            }
            if (status.equals(0)) {
                LocalDateTime updateTime = fileArtifact1.getUpdateTime();
                if
            }
        }

    }


}
