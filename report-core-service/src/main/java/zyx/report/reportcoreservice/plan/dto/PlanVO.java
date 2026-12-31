package zyx.report.reportcoreservice.plan.dto;

import lombok.Data;

import java.time.LocalDateTime;
import java.util.List;

/**
 * 报送计划列表/详情展示对象。
 */
@Data
public class PlanVO {
    private Long id;
    private String planName;
    private String periodType;
    private String periodTypeName;
    private String cronExpr;
    /** 1自动发布 0只生成草稿 */
    private Integer autoPublish;
    /** 1启用 0停用 */
    private Integer status;
    /** 下次自动生成时间 */
    private LocalDateTime nextGenerateTime;
    private List<Long> reportIds;
    private List<String> reportNames;
    private LocalDateTime createTime;
    private LocalDateTime updateTime;
}
