package zyx.report.reportfileservice.artifact.consumer;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.dao.DuplicateKeyException;
import zyx.report.reportfileservice.artifact.entity.FileArtifact;
import zyx.report.reportfileservice.artifact.mapper.FileArtifactMapper;

import java.time.LocalDateTime;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class ReportFileConsumerTest {

    private final FileArtifactMapper mapper = mock(FileArtifactMapper.class);
    private final ReportFileConsumer consumer = new ReportFileConsumer(mapper, new ObjectMapper());

    private static final String MSG = "{\"batchNo\":\"RPT_1_20261230\",\"fillDataId\":1}";

    private FileArtifact existing(int status, LocalDateTime updateTime) {
        FileArtifact a = new FileArtifact();
        a.setBatchNo("RPT_1_20261230");
        a.setStatus(status);
        a.setUpdateTime(updateTime);
        return a;
    }

    @Test
    @DisplayName("首次消费：唯一索引插入成功即认领成功，不查不改")
    void firstConsumeClaims() {
        assertDoesNotThrow(() -> consumer.onMessage(MSG));
        verify(mapper).insert(any(FileArtifact.class));
        verify(mapper, never()).selectOne(any());
        verify(mapper, never()).refreshStale(anyString(), any());
    }

    @Test
    @DisplayName("重复消息-已成功：直接 ACK 跳过，不重复处理")
    void duplicateOnSuccessSkips() {
        when(mapper.insert(any(FileArtifact.class))).thenThrow(new DuplicateKeyException("uk_batch_no"));
        when(mapper.selectOne(any())).thenReturn(existing(1, LocalDateTime.now()));

        assertDoesNotThrow(() -> consumer.onMessage(MSG));
        verify(mapper, never()).refreshStale(anyString(), any());
    }

    @Test
    @DisplayName("重复消息-失败终态：直接 ACK 跳过")
    void duplicateOnFailedSkips() {
        when(mapper.insert(any(FileArtifact.class))).thenThrow(new DuplicateKeyException("uk_batch_no"));
        when(mapper.selectOne(any())).thenReturn(existing(2, LocalDateTime.now().minusHours(1)));

        assertDoesNotThrow(() -> consumer.onMessage(MSG));
        verify(mapper, never()).refreshStale(anyString(), any());
    }

    @Test
    @DisplayName("重复消息-处理中且未超时：抛异常交给 MQ 重投（RECONSUME_LATER）")
    void duplicateOnFreshProcessingRetries() {
        when(mapper.insert(any(FileArtifact.class))).thenThrow(new DuplicateKeyException("uk_batch_no"));
        when(mapper.selectOne(any())).thenReturn(existing(0, LocalDateTime.now().minusSeconds(30)));

        assertThrows(IllegalStateException.class, () -> consumer.onMessage(MSG));
        verify(mapper, never()).refreshStale(anyString(), any());
    }

    @Test
    @DisplayName("重复消息-处理中超时：CAS 接管成功（refreshStale 返回 1）后继续处理")
    void staleProcessingTakeover() {
        when(mapper.insert(any(FileArtifact.class))).thenThrow(new DuplicateKeyException("uk_batch_no"));
        when(mapper.selectOne(any())).thenReturn(existing(0, LocalDateTime.now().minusMinutes(6)));
        when(mapper.refreshStale(eq("RPT_1_20261230"), any(LocalDateTime.class))).thenReturn(1);

        assertDoesNotThrow(() -> consumer.onMessage(MSG));
        verify(mapper).refreshStale(eq("RPT_1_20261230"), any(LocalDateTime.class));
    }

    @Test
    @DisplayName("重复消息-处理中超时但被别人抢先接管（refreshStale 返回 0）：跳过 ACK")
    void staleProcessingTakeoverLoses() {
        when(mapper.insert(any(FileArtifact.class))).thenThrow(new DuplicateKeyException("uk_batch_no"));
        when(mapper.selectOne(any())).thenReturn(existing(0, LocalDateTime.now().minusMinutes(6)));
        when(mapper.refreshStale(eq("RPT_1_20261230"), any(LocalDateTime.class))).thenReturn(0);

        assertDoesNotThrow(() -> consumer.onMessage(MSG));
    }

    @Test
    @DisplayName("脏消息：无 batchNo 或非 JSON，直接丢弃 ACK，不碰数据库")
    void invalidMessageAcked() {
        assertDoesNotThrow(() -> consumer.onMessage("{\"fillDataId\":1}"));
        assertDoesNotThrow(() -> consumer.onMessage("not-a-json"));
        assertDoesNotThrow(() -> consumer.onMessage(""));
        verify(mapper, never()).insert(any(FileArtifact.class));
    }
}
