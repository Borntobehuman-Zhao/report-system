package zyx.report.reportcoreservice.indicator.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Getter;
import lombok.Setter;

import java.time.LocalDateTime;

/**
 * biz_indicator 指标字典实体（树形结构，parent_id=0 为根节点）。
 */
@TableName("biz_indicator")
@Getter
@Setter
public class BizIndicator {

    @TableId(type = IdType.AUTO)
    private Long id;
    private Long reportId;
    private Long parentId;
    private String indicatorCode;
    private String indicatorName;
    private Integer nodeType;
    private Integer dataType;
    private String unit;
    private Integer decimalPlaces;
    private Integer sortNo;
    private Integer isRequired;
    private Integer isSensitive;
    private Integer status;
    private LocalDateTime createTime;
    private LocalDateTime updateTime;
}
