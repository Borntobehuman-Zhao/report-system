package zyx.report.reportcoreservice.fill.dto;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotEmpty;
import lombok.Data;

import java.util.List;

/**
 * 提交填报入参：填报数据 id 与明细列表（带校验注解）。
 */
@Data
public class FillSubmitDTO {

    @NotEmpty(message = "填报明细不能为空")
    @Valid
    private List<FillItemDTO> items;

}
