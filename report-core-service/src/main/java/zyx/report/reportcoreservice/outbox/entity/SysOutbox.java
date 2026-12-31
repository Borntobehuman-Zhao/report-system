package zyx.report.reportcoreservice.outbox.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

/**
 * sys_outbox 本地消息表实体：biz_key 为批次号，status 0待发送/1已发送/2失败废弃。
 */
@Data
@TableName("sys_outbox")
public class SysOutbox {
    @TableId(type = IdType.AUTO)
    private Long id;
    private String bizKey;
    private String topic;
    private String payload;
    private Integer status;
    private Integer retryCount;
    private LocalDateTime nextRetryTime;
    private LocalDateTime createTime;
    private LocalDateTime updateTime;
}
