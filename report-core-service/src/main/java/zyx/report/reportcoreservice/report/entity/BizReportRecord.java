package zyx.report.reportcoreservice.report.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

/**
 * biz_report_record 上报批次实体：batch_no 幂等键，report_status 0处理中/1成功/2失败，记录 file_url/error_msg。
 */
@Data
@TableName("biz_report_record")
public class BizReportRecord {
    @TableId(type = IdType.AUTO)
    private Long id;
    private String batchNo;
    private Long fillDataId;
    private Integer reportStatus;
    private String fileUrl;
    private String errorMsg;
    private Integer retryCount;
    private LocalDateTime createTime;
    private LocalDateTime updateTime;
}
