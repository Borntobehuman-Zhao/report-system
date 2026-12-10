package zyx.report.reportcoreservice.fill.controller;

import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;
import zyx.report.reportcoreservice.common.result.JsonData;
import zyx.report.reportcoreservice.fill.dto.FillItemDTO;
import zyx.report.reportcoreservice.fill.dto.FillSubmitDTO;
import zyx.report.reportcoreservice.fill.entity.BizFillItem;
import zyx.report.reportcoreservice.fill.service.FillService;

import java.util.List;

@RestController
@RequestMapping("/fill")
@RequiredArgsConstructor
public class FillController {

    private final FillService fillService;

    @PostMapping("/{id}/submit")
    public JsonData<Void> submit(@PathVariable Long id, @RequestBody @Valid FillSubmitDTO dto) {
        fillService.submit(id, toEntities(dto.getItems()));
        return JsonData.buildSuccess();
    }


    private List<BizFillItem> toEntities(List<FillItemDTO> items) {
        return items.stream()
            .map(dto -> {
                BizFillItem entity = new BizFillItem();
                entity.setIndicatorId(dto.getIndicatorId());
                entity.setValue(dto.getValue());
                return entity;
            }).toList();
    }
}

