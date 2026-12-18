package zyx.report.reportcoreservice.report.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

/**
 * 报表定义（国资委下发模板，按版本保存）
 */
@Data
@TableName("biz_report")
public class BizReport {

    @TableId(type = IdType.AUTO)
    private Long id;

    /** 报表编码，如 ZCFZ */
    private String reportCode;

    /** 报表名称 */
    private String reportName;

    /** 模板版本：国资委改版时新增版本，老任务仍引用老版本 */
    private String templateVersion;

    /** 周期类型：MONTH/QUARTER/YEAR */
    private String periodType;

    /** 任务下报表顺序 */
    private Integer sortNo;

    /** 状态：1启用 0停用 */
    private Integer status;

    private LocalDateTime createTime;

    private LocalDateTime updateTime;
}
