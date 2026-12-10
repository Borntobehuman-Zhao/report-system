package zyx.report.reportcoreservice.fill.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

@Data
@TableName("biz_fill_item")
public class BizFillItem {
    @TableId(type = IdType.AUTO)
    private Long id;
    private Long fillDataId;
    private Long indicatorId;
    @TableField("`value`")
    private String value;
    private LocalDateTime createTime;
    private LocalDateTime updateTime;
}
