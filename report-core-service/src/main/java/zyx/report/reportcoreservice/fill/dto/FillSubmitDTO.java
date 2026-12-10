package zyx.report.reportcoreservice.fill.dto;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotEmpty;
import lombok.Data;

import java.util.List;

@Data
public class FillSubmitDTO {

    @NotEmpty(message = "填报明细不能为空")
    @Valid
    private List<FillItemDTO> items;

}
