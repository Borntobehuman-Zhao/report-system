package zyx.report.reportcoreservice.flow.listener;

import lombok.extern.slf4j.Slf4j;
import org.flowable.common.engine.api.delegate.event.*;
import org.flowable.engine.RuntimeService;
import org.flowable.engine.runtime.ProcessInstance;
import org.flowable.task.service.impl.persistence.entity.TaskEntity;
import org.springframework.context.annotation.Lazy;
import org.springframework.stereotype.Component;
import zyx.report.reportcoreservice.fill.service.FillService;
import zyx.report.reportcoreservice.flow.FlowKeys;


/**
 * Flowable 任务完成监听器：审批任务结束时根据 pass 结果推进 biz_fill_data 业务状态（通过→待上报，退回→已退回）。
 */
@Slf4j
@Component
public class FillTaskCompletedListener implements FlowableEventListener {

    private final RuntimeService runtimeService;
    private final FillService fillService;

    /**
     * @Lazy 打断循环依赖：
     * FillService → RuntimeService → ProcessEngine → FlowableConfig → Listener → FillService
     * 用代理注入，启动时不再立即触发 FillService / RuntimeService 的创建
     */
    public FillTaskCompletedListener(@Lazy RuntimeService runtimeService,
                                     @Lazy FillService fillService) {
        this.runtimeService = runtimeService;
        this.fillService = fillService;
    }

    @Override
    public void onEvent(FlowableEvent event) {
        if (event.getType() != FlowableEngineEventType.TASK_COMPLETED) return;

        if (!(event instanceof FlowableEntityEvent entityEvent)
            || !(entityEvent.getEntity() instanceof TaskEntity task)) {
            return;
        }
        if (!"approve".equals(task.getTaskDefinitionKey())) {
            return;
        }
        try {
            String piId = task.getProcessInstanceId();
            ProcessInstance pi = runtimeService.createProcessInstanceQuery()
                .processInstanceId(piId).singleResult();
            String businessKey = pi == null ? null : pi.getBusinessKey();
            if (businessKey == null || !businessKey.matches("\\d+")) {
                log.error("businessKey 非法，跳过状态回写 pi={} key={}", piId, businessKey);
                return;
            }
            Long fillDataId = Long.valueOf(businessKey);
            Boolean pass = runtimeService.getVariable(piId, FlowKeys.VAR_PASS, Boolean.class);
            fillService.transitAfterApprove(fillDataId, Boolean.TRUE.equals(pass));
        } catch (Exception e) {
            log.error("审批完成监听器处理失败，不影响流程推进", e);
        }

       /* if (event instanceof FlowableEngineEvent engineEvent) {
            TaskEntity task = (TaskEntity) ((FlowableEntityEvent) event).getEntity();

            if (!FlowKeys.FILL_APPROVAL.equals(task.getTaskDefinitionKey())) return;

            String processInstanceId = engineEvent.getProcessInstanceId();
            ProcessInstance processInstance = runtimeService.createProcessInstanceQuery()
                .processInstanceId(processInstanceId)
                .singleResult();
            String businessKey = processInstance.getBusinessKey();
            if (businessKey == null || businessKey.isBlank()) {
                throw new BizException(BizCodeEnum.INTERNAL_SERVER_ERROR, "存在脏数据清及时处理");
            }
            Long fillDataId = Long.valueOf(businessKey);

            Boolean pass = runtimeService.getVariable(processInstanceId, FlowKeys.VAR_PASS, Boolean.class);
            Boolean.TRUE.equals(pass);

            fillService.transitAfterApprove(fillDataId, pass);
        }*/
    }

    @Override
    public boolean isFailOnException() {
        return false;
    }

    @Override
    public boolean isFireOnTransactionLifecycleEvent() {
        return false;
    }

    @Override
    public String getOnTransaction() {
        return null;
    }
}
