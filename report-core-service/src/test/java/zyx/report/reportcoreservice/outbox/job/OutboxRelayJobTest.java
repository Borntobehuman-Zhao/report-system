package zyx.report.reportcoreservice.outbox.job;

import org.apache.rocketmq.client.producer.SendResult;
import org.apache.rocketmq.client.producer.SendStatus;
import org.apache.rocketmq.spring.core.RocketMQTemplate;
import org.apache.rocketmq.spring.support.RocketMQHeaders;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.messaging.Message;
import zyx.report.reportcoreservice.outbox.entity.SysOutbox;
import zyx.report.reportcoreservice.outbox.mapper.SysOutboxMapper;

import java.time.LocalDateTime;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class OutboxRelayJobTest {

    private final SysOutboxMapper outboxMapper = mock(SysOutboxMapper.class);
    private final RocketMQTemplate rocketMQTemplate = mock(RocketMQTemplate.class);
    private final OutboxRelayJob job = new OutboxRelayJob(outboxMapper, rocketMQTemplate);

    private SysOutbox message(long id, int retryCount) {
        SysOutbox msg = new SysOutbox();
        msg.setId(id);
        msg.setBizKey("RPT_" + id + "_20261224");
        msg.setTopic("report-file-generate");
        msg.setPayload("{\"batchNo\":\"RPT_" + id + "_20261224\",\"fillDataId\":" + id + "}");
        msg.setStatus(0);
        msg.setRetryCount(retryCount);
        return msg;
    }

    private SendResult sendOk() {
        SendResult result = mock(SendResult.class);
        when(result.getSendStatus()).thenReturn(SendStatus.SEND_OK);
        return result;
    }

    @Test
    @DisplayName("成功路径：构造带 KEYS 的消息并发送，markSent 成功，不调 markFailed")
    void success() {
        when(outboxMapper.selectList(any())).thenReturn(List.of(message(1L, 0)));
        SendResult ok = sendOk();
        when(rocketMQTemplate.syncSend(eq("report-file-generate"), any(Message.class), eq(3000L)))
            .thenReturn(ok);
        when(outboxMapper.markSent(1L)).thenReturn(1);

        job.relay();

        ArgumentCaptor<Message<String>> captor = ArgumentCaptor.forClass(Message.class);
        verify(rocketMQTemplate).syncSend(eq("report-file-generate"), captor.capture(), eq(3000L));
        assertEquals("RPT_1_20261224", captor.getValue().getHeaders().get(RocketMQHeaders.KEYS));
        assertEquals("{\"batchNo\":\"RPT_1_20261224\",\"fillDataId\":1}", captor.getValue().getPayload());

        verify(outboxMapper).markSent(1L);
        verify(outboxMapper, never()).markFailed(anyLong(), any());
    }

    @Test
    @DisplayName("失败路径：发送抛异常后调 markFailed，next_retry_time 推后 5s（retryCount=0）")
    void failureBackoff() {
        when(outboxMapper.selectList(any())).thenReturn(List.of(message(1L, 0)));
        when(rocketMQTemplate.syncSend(anyString(), any(Message.class), anyLong()))
            .thenThrow(new RuntimeException("模拟发送失败"));

        LocalDateTime before = LocalDateTime.now();
        job.relay();
        LocalDateTime after = LocalDateTime.now();

        verify(outboxMapper, never()).markSent(anyLong());
        ArgumentCaptor<LocalDateTime> captor = ArgumentCaptor.forClass(LocalDateTime.class);
        verify(outboxMapper).markFailed(eq(1L), captor.capture());
        LocalDateTime nextRetryTime = captor.getValue();
        assertFalse(nextRetryTime.isBefore(before.plusSeconds(5)));
        assertFalse(nextRetryTime.isAfter(after.plusSeconds(5)));
    }

    @Test
    @DisplayName("退避封顶：retryCount=6 时推后 320s")
    void backoffCapped() {
        when(outboxMapper.selectList(any())).thenReturn(List.of(message(1L, 6)));
        when(rocketMQTemplate.syncSend(anyString(), any(Message.class), anyLong()))
            .thenThrow(new RuntimeException("模拟发送失败"));

        LocalDateTime before = LocalDateTime.now();
        job.relay();
        LocalDateTime after = LocalDateTime.now();

        ArgumentCaptor<LocalDateTime> captor = ArgumentCaptor.forClass(LocalDateTime.class);
        verify(outboxMapper).markFailed(eq(1L), captor.capture());
        LocalDateTime nextRetryTime = captor.getValue();
        assertFalse(nextRetryTime.isBefore(before.plusSeconds(320)));
        assertFalse(nextRetryTime.isAfter(after.plusSeconds(320)));
    }

    @Test
    @DisplayName("一条失败不影响后面的消息")
    void oneFailureDoesNotStopBatch() {
        SysOutbox first = message(1L, 0);
        first.setTopic("fail-topic");
        when(outboxMapper.selectList(any())).thenReturn(List.of(first, message(2L, 0)));
        SendResult ok = sendOk();
        when(rocketMQTemplate.syncSend(eq("fail-topic"), any(Message.class), anyLong()))
            .thenThrow(new RuntimeException("模拟发送失败"));
        when(rocketMQTemplate.syncSend(eq("report-file-generate"), any(Message.class), anyLong()))
            .thenReturn(ok);
        when(outboxMapper.markSent(2L)).thenReturn(1);

        job.relay();

        verify(outboxMapper).markFailed(eq(1L), any(LocalDateTime.class));
        verify(outboxMapper).markSent(2L);
    }

    @Test
    @DisplayName("脏数据：payload 为空时不发 MQ，标记废弃，不进入退避重试")
    void blankPayloadDoesNotSend() {
        SysOutbox bad = message(1L, 0);
        bad.setPayload(" ");
        when(outboxMapper.selectList(any())).thenReturn(List.of(bad));
        when(outboxMapper.markDead(1L)).thenReturn(1);

        job.relay();

        verify(rocketMQTemplate, never()).syncSend(anyString(), any(Message.class), anyLong());
        verify(outboxMapper).markDead(1L);
        verify(outboxMapper, never()).markFailed(anyLong(), any());
    }

    @Test
    @DisplayName("没有待发送消息：直接返回，不碰 mark 方法")
    void emptyBatch() {
        when(outboxMapper.selectList(any())).thenReturn(List.of());

        job.relay();

        verify(outboxMapper, never()).markSent(anyLong());
        verify(outboxMapper, never()).markFailed(anyLong(), any());
    }
}
