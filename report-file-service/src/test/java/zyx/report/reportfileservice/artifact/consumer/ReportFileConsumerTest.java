package zyx.report.reportfileservice.artifact.consumer;

import com.baomidou.mybatisplus.core.MybatisConfiguration;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.baomidou.mybatisplus.core.metadata.TableInfoHelper;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.apache.ibatis.builder.MapperBuilderAssistant;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.dao.DuplicateKeyException;
import zyx.report.reportfileservice.artifact.entity.FileArtifact;
import zyx.report.reportfileservice.artifact.mapper.FileArtifactMapper;
import zyx.report.reportfileservice.artifact.service.ReportFileProcessor;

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

    private static final String MSG = "{\"batchNo\":\"RPT_1_20261230\",\"fillDataId\":1}";

    private final FileArtifactMapper mapper = mock(FileArtifactMapper.class);
    private final ReportFileProcessor processor = mock(ReportFileProcessor.class);
    private final ReportFileConsumer consumer = new ReportFileConsumer(mapper, new ObjectMapper(), processor);

    /** 纯 Mockito 单测没有 MP 容器，手动初始化实体元数据，否则 LambdaUpdateWrapper.set() 找不到 lambda 缓存 */
    @BeforeAll
    static void initTableInfo() {
        TableInfoHelper.initTableInfo(new MapperBuilderAssistant(new MybatisConfiguration(), ""), FileArtifact.class);
    }

    private FileArtifact existing(int status, LocalDateTime updateTime) {
        FileArtifact a = new FileArtifact();
        a.setBatchNo("RPT_1_20261230");
        a.setStatus(status);
        a.setUpdateTime(updateTime);
        return a;
    }

    private void insertConflict() {
        when(mapper.insert(any(FileArtifact.class))).thenThrow(new DuplicateKeyException("uk_batch_no"));
    }

    @Test
    @DisplayName("首次消费：insert 成功即认领成功，交给 Processor 处理")
    void firstConsumeClaims() {
        assertDoesNotThrow(() -> consumer.onMessage(MSG));
        verify(mapper).insert(any(FileArtifact.class));
        verify(mapper, never()).selectOne(any());
        verify(mapper, never()).refreshStale(anyString(), any());
        verify(processor).process("RPT_1_20261230", 1L);
    }

    @Test
    @DisplayName("重复消息-已成功(status=1)：不重做文件，但补发一次成功回调")
    void duplicateOnSuccessRetriesCallback() {
        insertConflict();
        when(mapper.selectOne(any())).thenReturn(existing(1, LocalDateTime.now()));

        assertDoesNotThrow(() -> consumer.onMessage(MSG));
        verify(mapper, never()).refreshStale(anyString(), any());
        verify(mapper, never()).update(any(LambdaUpdateWrapper.class));
        verify(processor).retrySuccessCallback("RPT_1_20261230");
        verify(processor, never()).process(anyString(), any());
    }

    @Test
    @DisplayName("重复消息-已成功但补发回调失败：异常抛出，交给 MQ 继续重试")
    void duplicateOnSuccessCallbackFailureRetries() {
        insertConflict();
        when(mapper.selectOne(any())).thenReturn(existing(1, LocalDateTime.now()));
        org.mockito.Mockito.doThrow(new RuntimeException("回调 core 失败"))
            .when(processor).retrySuccessCallback("RPT_1_20261230");

        assertThrows(RuntimeException.class, () -> consumer.onMessage(MSG));
    }

    @Test
    @DisplayName("重复消息-失败终态(status=2)：CAS 重新认领，rows=1 时继续处理")
    void duplicateOnFailedReclaims() {
        insertConflict();
        when(mapper.selectOne(any())).thenReturn(existing(2, LocalDateTime.now().minusHours(1)));
        when(mapper.update(any(LambdaUpdateWrapper.class))).thenReturn(1);

        assertDoesNotThrow(() -> consumer.onMessage(MSG));
        verify(mapper).update(any(LambdaUpdateWrapper.class));
        verify(processor).process("RPT_1_20261230", 1L);
    }

    @Test
    @DisplayName("重复消息-失败终态但被别人抢走(rows=0)：不抛异常、当作跳过")
    void duplicateOnFailedReclaimLoses() {
        insertConflict();
        when(mapper.selectOne(any())).thenReturn(existing(2, LocalDateTime.now()));
        when(mapper.update(any(LambdaUpdateWrapper.class))).thenReturn(0);

        assertDoesNotThrow(() -> consumer.onMessage(MSG));
    }

    @Test
    @DisplayName("处理中且未超时：抛异常交给 MQ 重投（RECONSUME_LATER）")
    void duplicateOnFreshProcessingRetries() {
        insertConflict();
        when(mapper.selectOne(any())).thenReturn(existing(0, LocalDateTime.now().minusSeconds(30)));

        assertThrows(RuntimeException.class, () -> consumer.onMessage(MSG));
        verify(mapper, never()).refreshStale(anyString(), any());
    }

    @Test
    @DisplayName("处理中超时：refreshStale 返回 1 接管成功")
    void staleProcessingTakeoverSuccess() {
        insertConflict();
        when(mapper.selectOne(any())).thenReturn(existing(0, LocalDateTime.now().minusMinutes(6)));
        when(mapper.refreshStale(eq("RPT_1_20261230"), any(LocalDateTime.class))).thenReturn(1);

        assertDoesNotThrow(() -> consumer.onMessage(MSG));
        verify(mapper).refreshStale(eq("RPT_1_20261230"), any(LocalDateTime.class));
        verify(processor).process("RPT_1_20261230", 1L);
    }

    @Test
    @DisplayName("处理中超时但被别人抢先接管（refreshStale 返回 0）：跳过 ACK")
    void staleProcessingTakeoverLoses() {
        insertConflict();
        when(mapper.selectOne(any())).thenReturn(existing(0, LocalDateTime.now().minusMinutes(6)));
        when(mapper.refreshStale(eq("RPT_1_20261230"), any(LocalDateTime.class))).thenReturn(0);

        assertDoesNotThrow(() -> consumer.onMessage(MSG));
    }

    @Test
    @DisplayName("脏消息：非 JSON / 缺 batchNo → 抛异常交给 MQ 重试（3 次后进 DLQ），不碰数据库")
    void invalidMessageThrows() {
        assertThrows(RuntimeException.class, () -> consumer.onMessage("not-a-json"));
        assertThrows(RuntimeException.class, () -> consumer.onMessage("{\"fillDataId\":1}"));
        verify(mapper, never()).insert(any(FileArtifact.class));
    }

    @Test
    @DisplayName("回查不到记录（极端并发删除）：warn 后跳过")
    void existingNullSkips() {
        insertConflict();
        when(mapper.selectOne(any())).thenReturn(null);

        assertDoesNotThrow(() -> consumer.onMessage(MSG));
    }
}
