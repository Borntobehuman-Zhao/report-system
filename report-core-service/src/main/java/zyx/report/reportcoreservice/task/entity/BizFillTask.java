package zyx.report.reportcoreservice.task.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

/**
 * biz_fill_task 填报任务实体：一次上报任务下每张报表一条填报任务。
 */
@Data
@TableName("biz_fill_task")
public class BizFillTask {
    @TableId(type = IdType.AUTO)
    private Long id;
    private Long reportTaskId;
    private Long reportId;
    private LocalDateTime deadline;
    private Integer status;
    private LocalDateTime createTime;
    private LocalDateTime updateTime;
}
