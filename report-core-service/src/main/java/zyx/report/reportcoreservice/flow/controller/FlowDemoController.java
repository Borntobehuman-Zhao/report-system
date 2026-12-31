package zyx.report.reportcoreservice.flow.controller;


import lombok.RequiredArgsConstructor;
import org.flowable.engine.RuntimeService;
import org.flowable.engine.TaskService;
import org.flowable.engine.runtime.ProcessInstance;
import org.flowable.task.api.Task;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import zyx.report.common.result.JsonData;
import zyx.report.reportcoreservice.auth.annotation.RequireRole;
import zyx.report.reportcoreservice.auth.enums.RoleEnum;
import zyx.report.reportcoreservice.flow.FlowKeys;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Flowable 演示接口：查询待办任务、完成审批任务，用于理解流程引擎用法。仅管理员可用。
 */
@RequiredArgsConstructor
@RestController
@RequestMapping("/flow/demo")
@RequireRole(RoleEnum.ADMIN)
public class FlowDemoController {

    private final RuntimeService runtimeService;
    private final TaskService taskService;


    /**
     * 起一个实例，看有没有待办
     */
    @GetMapping
    public JsonData<Map<String, Object>> start() {
        ProcessInstance pi = runtimeService.startProcessInstanceByKey(
            FlowKeys.FILL_APPROVAL,
            "demo-" + System.currentTimeMillis(),   // businessKey
            Map.of("fillDataId", 1L));

        List<Task> tasks = taskService.createTaskQuery()
            .processInstanceId(pi.getId()).list();

        Map<String, Object> r = new LinkedHashMap<>();
        r.put("processInstanceId", pi.getId());
        r.put("taskCount", tasks.size());
        r.put("taskKeys", tasks.stream().map(Task::getTaskDefinitionKey).toList());
        r.put("assignees", tasks.stream().map(Task::getAssignee).toList());
        return JsonData.buildSuccess(r);
    }

    /**
     * 处理待办，验证网关分流：pass=true 走通过，false 走退回
     */
    @PostMapping("/{taskId}/complete")
    public JsonData<Void> complete(@PathVariable String taskId, @RequestParam boolean pass) {
        taskService.complete(taskId, Map.of("pass", pass));
        return JsonData.buildSuccess();
    }

}
