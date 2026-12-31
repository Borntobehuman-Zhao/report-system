package zyx.report.reportcoreservice.task.service;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.BeanUtils;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import zyx.report.common.exception.BizException;
import zyx.report.reportcoreservice.common.enums.BizCodeEnum;
import zyx.report.reportcoreservice.fill.mapper.BizFillDataMapper;
import zyx.report.reportcoreservice.report.entity.BizReport;
import zyx.report.reportcoreservice.report.mapper.BizReportMapper;
import zyx.report.reportcoreservice.task.dto.ReportTaskCreateDTO;
import zyx.report.reportcoreservice.task.dto.ReportTaskVO;
import zyx.report.reportcoreservice.task.entity.BizReportTask;
import zyx.report.reportcoreservice.task.mapper.BizFillTaskMapper;
import zyx.report.reportcoreservice.task.mapper.BizReportTaskMapper;
import zyx.report.reportcoreservice.task.mapper.BizReportTaskReportMapper;

import java.util.List;
import java.util.Objects;

/**
 * 上报任务业务服务：创建任务（勾选填报表）、发布任务（按勾选报表生成填报任务/填报数据）与查询。
 */
@Service
@Slf4j
@RequiredArgsConstructor
public class ReportTaskService {

    private final BizFillTaskMapper fillTaskMapper;
    private final BizReportTaskMapper taskMapper;
    private final BizFillDataMapper fillDataMapper;
    /** 任务-填报表关联（任务勾选的报表） */
    private final BizReportTaskReportMapper taskReportMapper;
    /** 报表定义：创建任务时校验勾选的报表是否存在且启用 */
    private final BizReportMapper reportMapper;

    /**
     * 创建上报任务（草稿状态）：保存任务基本信息 + 勾选的填报表。
     */
    @Transactional(rollbackFor = Exception.class)
    public Long create(ReportTaskCreateDTO dto) {
        // 1. 校验并去重勾选的填报表：必须至少一张、都存在且启用
        List<Long> reportIds = dto.getReportIds() == null ? List.of()
            : dto.getReportIds().stream().filter(Objects::nonNull).distinct().toList();
        if (reportIds.isEmpty()) {
            throw new BizException(BizCodeEnum.PARAM_ERROR, "请至少选择一张填报表");
        }
        List<BizReport> reports = reportMapper.selectList(Wrappers.<BizReport>lambdaQuery()
            .in(BizReport::getId, reportIds)
            .eq(BizReport::getStatus, 1));
        if (reports.size() != reportIds.size()) {
            throw new BizException(BizCodeEnum.PARAM_ERROR, "存在无效或已停用的填报表");
        }

        // 2. 插入上报任务（草稿）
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

        // 3. 保存任务勾选的填报表（发布时按它派生填报任务）
        taskReportMapper.insertBatch(task.getId(), reportIds);
        return task.getId();
    }

    /**
     * 发布：1草稿 → 2已发布，并只为任务勾选的填报表派生填报任务 + 对应的填报数据。
     * 链路：biz_report_task（上报活动）
     *   → biz_report_task_report（勾选的填报表）
     *   → biz_fill_task（任务×报表）
     *   → biz_fill_data（每张报表一条可填报记录）；
     * 指标不挂在任务上，指标属于报表模板（biz_indicator.report_id），填报时按 report_id 加载。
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
        int fillTaskCount = fillTaskMapper.deriveFillTasks(taskId, task.getDeadline());
        // 只生成 biz_fill_task 的话，填报页查的是 biz_fill_data，新任务不会出现可填报记录；
        // 所以发布时同步为每个填报任务生成一条填报数据（单主体 org_id=1，待填报 0）
        fillDataMapper.deriveFillData(taskId);
        return fillTaskCount;
    }

    /**
     * 任务列表（前端任务管理页用）：按 id 倒序，最新创建的在最上面；附带勾选的填报表
     */
    public List<ReportTaskVO> list() {
        return taskMapper.selectList(Wrappers.<BizReportTask>lambdaQuery()
                .orderByDesc(BizReportTask::getId))
            .stream()
            .map(this::toVO)
            .toList();
    }

    public ReportTaskVO detail(Long taskId) {
        BizReportTask task = taskMapper.selectById(taskId);
        if (task == null) {
            throw new BizException(BizCodeEnum.TASK_NOT_FOUND, "id=" + taskId);
        }
        return toVO(task);
    }

    /**
     * 任务实体转展示对象：补充勾选的填报表 ID 与名称
     */
    private ReportTaskVO toVO(BizReportTask task) {
        ReportTaskVO vo = new ReportTaskVO();
        BeanUtils.copyProperties(task, vo);
        vo.setReportIds(taskReportMapper.selectReportIdsByTaskId(task.getId()));
        vo.setReportNames(taskReportMapper.selectReportNamesByTaskId(task.getId()));
        return vo;
    }
}
