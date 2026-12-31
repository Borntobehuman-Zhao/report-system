package zyx.report.reportcoreservice.fill.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import lombok.Data;

/**
 * 填报明细入参：指标 id 与填报值。
 */
@Data
public class FillItemDTO {

    @NotNull(message = "指标ID不能为空")
    private Long indicatorId;

    @NotBlank(message = "填报值不能为空")
    @Size(max = 512, message = "填报值不能超过512个字符")
    private String value;

}
