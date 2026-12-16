package zyx.report.reportcoreservice.indicator.dto;

import lombok.Data;

import java.util.List;

@Data
public class IndicatorNode {
    private Long id;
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
    private List<IndicatorNode> children;   // 只有分组节点会有子节点
}

