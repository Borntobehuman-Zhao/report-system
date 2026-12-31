package zyx.report.reportcoreservice.indicator.dto;

import jakarta.validation.constraints.*;
import lombok.Data;

/**
 * 指标新增/修改入参（含分组校验注解与层级/编码约束）。
 */
@Data
public class IndicatorSaveDTO {

    /**
     * 新增不允许传 id，修改必须传 —— 分组校验的唯一用途就是这个
     */
    @Null(groups = ValidationGroups.Create.class, message = "新增时不能指定 id")
    @NotNull(groups = ValidationGroups.Update.class, message = "修改时必须指定 id")
    private Long id;

    @NotNull(message = "报表ID不能为空")
    private Long reportId;

    @NotNull(message = "父节点不能为空")
    private Long parentId;

    @NotBlank(message = "指标编码不能为空")
    @Size(max = 64, message = "指标编码不能超过64字符")
    private String indicatorCode;

    @NotBlank(message = "指标名称不能为空")
    @Size(max = 128, message = "指标名称不能超过128字符")
    private String indicatorName;

    @NotNull(message = "节点类型不能为空")
    @Min(value = 1, message = "节点类型只能是 1(分组) 或 2(指标)")
    @Max(value = 2, message = "节点类型只能是 1(分组) 或 2(指标)")
    private Integer nodeType;

    private Integer dataType;
    private String unit;
    private Integer decimalPlaces;
    private Integer sortNo;
    private Integer isRequired;
    private Integer isSensitive;
}
