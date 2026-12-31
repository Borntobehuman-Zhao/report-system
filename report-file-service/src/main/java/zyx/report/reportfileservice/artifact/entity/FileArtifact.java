package zyx.report.reportfileservice.artifact.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

/**
 * file_artifact 文件产物表实体（一个上报批次对应一条记录）。
 * batch_no 上有唯一索引 uk_batch_no，消费者依靠它做并发认领幂等。
 */
@Data
@TableName("file_artifact")
public class FileArtifact {
    @TableId(type = IdType.AUTO)
    private Long id;
    private String batchNo;
    private String objectKey;
    private String fileName;
    private Long fileSize;
    private String md5;
    private Integer status;
    private String errorMsg;
    private LocalDateTime createTime;
    private LocalDateTime updateTime;
}
