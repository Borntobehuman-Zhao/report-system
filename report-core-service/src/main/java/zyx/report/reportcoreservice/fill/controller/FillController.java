package zyx.report.reportcoreservice.fill.controller;

import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;
import zyx.report.common.result.JsonData;
import zyx.report.reportcoreservice.auth.annotation.RequireRole;
import zyx.report.reportcoreservice.auth.enums.RoleEnum;
import zyx.report.reportcoreservice.fill.dto.FillDataVO;
import zyx.report.reportcoreservice.fill.dto.FillDetailVO;
import zyx.report.reportcoreservice.fill.dto.FillItemDTO;
import zyx.report.reportcoreservice.fill.dto.FillSubmitDTO;
import zyx.report.reportcoreservice.fill.dto.TodoVO;
import zyx.report.reportcoreservice.fill.entity.BizFillItem;
import zyx.report.reportcoreservice.fill.service.FillService;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * 填报 HTTP 接口：提交填报、并发幂等测试、审批待办列表、审批通过/退回。
 */
@RestController
@RequestMapping("/fill")
@RequiredArgsConstructor
public class FillController {

    private final FillService fillService;

    /**
     * 填报数据列表（前端选择填报记录用）
     */
    @RequireRole({RoleEnum.ADMIN, RoleEnum.FILLER})
    @GetMapping("/list")
    public JsonData<List<FillDataVO>> list() {
        return JsonData.buildSuccess(fillService.listFillData());
    }

    /**
     * 填报数据详情 + 已有明细（前端回填输入框用）
     */
    @RequireRole({RoleEnum.ADMIN, RoleEnum.FILLER})
    @GetMapping("/{id}")
    public JsonData<FillDetailVO> detail(@PathVariable Long id) {
        return JsonData.buildSuccess(fillService.getFillDetail(id));
    }

    @RequireRole({RoleEnum.ADMIN, RoleEnum.FILLER})
    @PostMapping("/{id}/submit")
    public JsonData<Void> submit(@PathVariable Long id, @RequestBody @Valid FillSubmitDTO dto) {
        fillService.submit(id, toEntities(dto.getItems()));
        return JsonData.buildSuccess();
    }


    @RequireRole({RoleEnum.ADMIN, RoleEnum.FILLER})
    @GetMapping("/concurrent-test")
    public JsonData<Map<String, Object>> concurrentTest(
        @RequestParam Long id,
        @RequestParam(defaultValue = "10") int n) throws InterruptedException {

        ExecutorService pool = Executors.newFixedThreadPool(n);
        CountDownLatch start = new CountDownLatch(1);   // 发令枪
        CountDownLatch done = new CountDownLatch(n);    // 等所有线程结束
        AtomicInteger success = new AtomicInteger();
        Map<String, Integer> errors = new ConcurrentHashMap<>();

        for (int i = 0; i < n; i++) {
            final int seq = i;
            pool.submit(() -> {
                try {
                    start.await();                       // 所有线程卡在这里
                    BizFillItem item = new BizFillItem();
                    item.setIndicatorId(3L);
                    item.setValue("T" + seq);            // 每个线程自己的数据，不共享对象
                    List<BizFillItem> items = new ArrayList<>();
                    items.add(item);

                    fillService.submit(id, items);       // ← 真正被抢的方法
                    success.incrementAndGet();
                } catch (Exception e) {
                    errors.merge(e.getMessage() == null ? e.getClass().getSimpleName() : e.getMessage(),
                        1, Integer::sum);
                } finally {
                    done.countDown();
                }
            });
        }

        start.countDown();       // 开枪
        done.await();            // 等 10 个都结束
        pool.shutdown();

        Map<String, Object> r = new LinkedHashMap<>();
        r.put("threads", n);
        r.put("success", success.get());
        r.put("fail", n - success.get());
        r.put("errors", errors);
        return JsonData.buildSuccess(r);
    }

    @RequireRole({RoleEnum.ADMIN, RoleEnum.APPROVER})
    @GetMapping("/todo")
    public JsonData<List<TodoVO>> todo(@RequestParam String assignee) {
        return JsonData.buildSuccess(fillService.listTodo(assignee));
    }

    @RequireRole({RoleEnum.ADMIN, RoleEnum.APPROVER})
    @PostMapping("/{id}/approve")
    public JsonData<Void> approve(@PathVariable Long id, @RequestParam boolean pass) {
        fillService.approve(id, pass);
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

