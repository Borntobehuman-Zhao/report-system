package zyx.report.reportcoreservice.fill.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

/**
 * biz_fill_data 填报数据主表实体：一条记录对应某张报表的一次填报及状态/乐观锁版本。
 */
@Data
@TableName("biz_fill_data")
public class BizFillData {
    @TableId(type = IdType.AUTO)
    private Long id;
    private Long fillTaskId;
    private Long reportId;
    private Long orgId;
    private Integer bizStatus;
    private String processInstanceId;
    private Integer version;
    private LocalDateTime submitTime;
    private LocalDateTime createTime;
    private LocalDateTime updateTime;
}
