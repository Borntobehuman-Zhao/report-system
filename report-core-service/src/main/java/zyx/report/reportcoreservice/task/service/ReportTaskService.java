package zyx.report.reportcoreservice.task.service;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import zyx.report.reportcoreservice.common.enums.BizCodeEnum;
import zyx.report.common.exception.BizException;
import zyx.report.reportcoreservice.task.dto.ReportTaskCreateDTO;
import zyx.report.reportcoreservice.task.entity.BizReportTask;
import zyx.report.reportcoreservice.task.mapper.BizFillTaskMapper;
import zyx.report.reportcoreservice.task.mapper.BizReportTaskMapper;

import java.util.List;

/**
 * 上报任务业务服务：创建任务、发布任务（生成填报任务/填报数据）与查询。
 */
@Service
@Slf4j
@RequiredArgsConstructor
public class ReportTaskService {

    private final BizFillTaskMapper fillTaskMapper;
    private final BizReportTaskMapper taskMapper;


    /**
     * 创建上报任务（草稿状态）
     */
    @Transactional(rollbackFor = Exception.class)
    public Long create(ReportTaskCreateDTO dto) {
        BizReportTask task = new BizReportTask();
        task.setTaskCode(dto.getTaskCode());
        task.setTaskName(dto.getTaskName());
        task.setPeriod(dto.getPeriod());
        task.setTriggerType(dto.getTriggerType() == null ? "MANUAL" : dto.getTriggerType());
        task.setCronExpr(dto.getCronExpr());
        task.setDeadline(dto.getDeadline());
        task.setStatus(1);
        try {
            taskMapper.insert(task);
        } catch (DuplicateKeyException e) {
            throw new BizException(BizCodeEnum.TASK_CODE_REPEAT, "taskCode=" + dto.getTaskCode());
        }
        return task.getId();
    }

    /**
     * 发布：1草稿 → 2已发布，并派生填报任务
     */
    @Transactional(rollbackFor = Exception.class)
    public int publish(Long taskId) {
        BizReportTask task = taskMapper.selectById(taskId);
        if (task == null) {
            throw new BizException(BizCodeEnum.TASK_NOT_FOUND, "id=" + taskId);
        }
        if (task.getStatus() != 1) {
            throw new BizException(BizCodeEnum.STATUS_TRANSITION_DENIED, "只有草稿状态可以发布");
        }
        int rows = taskMapper.update(null, Wrappers
            .<BizReportTask>lambdaUpdate()
            .eq(BizReportTask::getId, taskId)
            .eq(BizReportTask::getStatus, 1)
            .set(BizReportTask::getStatus, 2));
        if (rows == 0) {
            throw new BizException(BizCodeEnum.STATUS_TRANSITION_DENIED, "并发冲突，请重试");
        }
        return fillTaskMapper.deriveFillTasks(taskId, task.getDeadline());
    }

    /**
     * 任务列表（前端任务管理页用）：按 id 倒序，最新创建的在最上面
     */
    public List<BizReportTask> list() {
        return taskMapper.selectList(Wrappers.<BizReportTask>lambdaQuery()
            .orderByDesc(BizReportTask::getId));
    }

    public BizReportTask detail(Long taskId) {
        BizReportTask task = taskMapper.selectById(taskId);
        if (task == null) {
            throw new BizException(BizCodeEnum.TASK_NOT_FOUND, "id=" + taskId);
        }
        return task;
    }
}
