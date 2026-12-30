package zyx.report.reportfileservice.artifact.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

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
