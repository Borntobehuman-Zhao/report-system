package zyx.report.reportcoreservice.plan.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

/**
 * biz_report_plan 报送计划（任务模板）实体：
 * 与 biz_report_task（某一期的任务实例）分离，按 cron 到点自动生成对应周期的上报任务。
 */
@Data
@TableName("biz_report_plan")
public class BizReportPlan {

    @TableId(type = IdType.AUTO)
    private Long id;
    /** 计划名称，如 月度快报 */
    private String planName;
    /** 周期类型：MONTH / QUARTER / YEAR */
    private String periodType;
    /** 生成规则（Spring 6 段 cron，如 0 0 9 1 * *） */
    private String cronExpr;
    /** 生成后是否自动发布：1自动发布（直接生成填报任务与数据） 0只生成草稿 */
    private Integer autoPublish;
    /** 状态：1启用 0停用 */
    private Integer status;
    /** 下次生成时间，调度器按它扫描；生成后按 cron 推进 */
    private LocalDateTime nextGenerateTime;
    private LocalDateTime createTime;
    private LocalDateTime updateTime;
}
