package zyx.report.reportcoreservice.plan.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.BeanUtils;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.scheduling.support.CronExpression;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;
import zyx.report.common.exception.BizException;
import zyx.report.reportcoreservice.common.enums.BizCodeEnum;
import zyx.report.reportcoreservice.plan.dto.PlanCreateDTO;
import zyx.report.reportcoreservice.plan.dto.PlanVO;
import zyx.report.reportcoreservice.plan.entity.BizReportPlan;
import zyx.report.reportcoreservice.plan.enums.PeriodTypeEnum;
import zyx.report.reportcoreservice.plan.mapper.BizReportPlanMapper;
import zyx.report.reportcoreservice.plan.mapper.BizReportPlanReportMapper;
import zyx.report.reportcoreservice.report.entity.BizReport;
import zyx.report.reportcoreservice.report.mapper.BizReportMapper;
import zyx.report.reportcoreservice.task.entity.BizReportTask;
import zyx.report.reportcoreservice.task.mapper.BizReportTaskMapper;
import zyx.report.reportcoreservice.task.mapper.BizReportTaskReportMapper;
import zyx.report.reportcoreservice.task.service.ReportTaskService;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Objects;

/**
 * 报送计划（任务模板）服务：计划配置周期类型 + cron + 勾选的填报表 + 是否自动发布；
 * 调度器到点后按计划自动生成某一期的 biz_report_task，并复用发布逻辑派生填报任务与填报数据。
 * 幂等：任务编码 = RT{planId}_{period}，唯一键 uk_task_code 保证同计划同周期只生成一次。
 */
@Service
@Slf4j
@RequiredArgsConstructor
public class ReportPlanService {

    private final BizReportPlanMapper planMapper;
    private final BizReportPlanReportMapper planReportMapper;
    private final BizReportTaskMapper taskMapper;
    private final BizReportTaskReportMapper taskReportMapper;
    private final BizReportMapper reportMapper;
    private final ReportTaskService reportTaskService;
    private final TransactionTemplate transactionTemplate;

    private static final String[] QUARTER_LABELS = {"一季度", "二季度", "三季度", "四季度"};

    /**
     * 新建报送计划：校验周期类型、cron、勾选的填报表，计算下次生成时间。
     */
    @Transactional(rollbackFor = Exception.class)
    public Long create(PlanCreateDTO dto) {
        if (!PeriodTypeEnum.isValid(dto.getPeriodType())) {
            throw new BizException(BizCodeEnum.PARAM_ERROR, "周期类型不合法 periodType=" + dto.getPeriodType());
        }
        String cronExpr = dto.getCronExpr().trim();
        CronExpression cron;
        try {
            cron = CronExpression.parse(cronExpr);
        } catch (IllegalArgumentException e) {
            throw new BizException(BizCodeEnum.PARAM_ERROR, "执行计划表达式不合法 cronExpr=" + cronExpr);
        }
        Integer autoPublish = dto.getAutoPublish() == null ? 1 : dto.getAutoPublish();
        if (autoPublish != 0 && autoPublish != 1) {
            throw new BizException(BizCodeEnum.PARAM_ERROR, "autoPublish 只能是 0 或 1");
        }

        // 校验勾选的填报表：去重、必须存在且启用
        List<Long> reportIds = dto.getReportIds() == null ? List.of()
            : dto.getReportIds().stream().filter(Objects::nonNull).distinct().toList();
        if (reportIds.isEmpty()) {
            throw new BizException(BizCodeEnum.PARAM_ERROR, "请至少选择一张填报表");
        }
        List<BizReport> reports = reportMapper.selectList(new LambdaQueryWrapper<BizReport>()
            .in(BizReport::getId, reportIds)
            .eq(BizReport::getStatus, 1));
        if (reports.size() != reportIds.size()) {
            throw new BizException(BizCodeEnum.PARAM_ERROR, "存在无效或已停用的填报表");
        }

        BizReportPlan plan = new BizReportPlan();
        plan.setPlanName(dto.getPlanName().trim());
        plan.setPeriodType(dto.getPeriodType());
        plan.setCronExpr(cronExpr);
        plan.setAutoPublish(autoPublish);
        plan.setStatus(1);
        plan.setNextGenerateTime(cron.next(LocalDateTime.now()));
        planMapper.insert(plan);
        planReportMapper.insertBatch(plan.getId(), reportIds);
        return plan.getId();
    }

    /**
     * 计划列表（前端报送计划页）：附带勾选的填报表 ID 与名称
     */
    public List<PlanVO> list() {
        return planMapper.selectList(new LambdaQueryWrapper<BizReportPlan>()
                .orderByDesc(BizReportPlan::getId))
            .stream()
            .map(this::toVO)
            .toList();
    }

    /**
     * 启用/停用计划；重新启用时从当前时间重新计算下次生成时间，避免把停用期间错过的触发点补跑
     */
    @Transactional(rollbackFor = Exception.class)
    public void updateStatus(Long id, Integer status) {
        if (status == null || (status != 0 && status != 1)) {
            throw new BizException(BizCodeEnum.PARAM_ERROR, "状态只能是 0 或 1");
        }
        BizReportPlan plan = requirePlan(id);
        BizReportPlan update = new BizReportPlan();
        update.setId(plan.getId());
        update.setStatus(status);
        if (status == 1) {
            update.setNextGenerateTime(parseCron(plan.getCronExpr()).next(LocalDateTime.now()));
        }
        planMapper.updateById(update);
    }

    /**
     * 手动立即生成当期任务（演示/补生成用）：周期取当前时间所在期；同计划同周期已生成则报错
     */
    @Transactional(rollbackFor = Exception.class)
    public String generateNow(Long planId) {
        BizReportPlan plan = requirePlan(planId);
        return generateTask(plan, LocalDateTime.now(), true);
    }

    /**
     * 调度器入口：扫描启用且到点的计划，逐个生成任务。
     * 每个计划用独立事务（TransactionTemplate），一个计划失败不影响其他计划；
     * 无论生成成功还是因重复跳过，都把 next_generate_time 推进到下一次，避免每分钟重复触发。
     */
    public int generateDuePlans() {
        LocalDateTime now = LocalDateTime.now();
        List<BizReportPlan> duePlans = planMapper.selectList(new LambdaQueryWrapper<BizReportPlan>()
            .eq(BizReportPlan::getStatus, 1)
            .le(BizReportPlan::getNextGenerateTime, now));
        int generated = 0;
        for (BizReportPlan plan : duePlans) {
            try {
                String taskCode = transactionTemplate.execute(
                    status -> generateTask(plan, plan.getNextGenerateTime(), false));
                if (taskCode != null) {
                    generated++;
                }
            } catch (Exception e) {
                log.error("报送计划自动生成任务失败 planId={} planName={}", plan.getId(), plan.getPlanName(), e);
            }
            try {
                advanceNextGenerateTime(plan.getId(), plan.getCronExpr(), now);
            } catch (Exception e) {
                log.error("推进计划下次生成时间失败 planId={}", plan.getId(), e);
            }
        }
        return generated;
    }

    /**
     * 生成某一期的任务（biz_report_task + 勾选的报表关联）；
     * autoPublish=1 时立即复用 ReportTaskService.publish 派生填报任务与填报数据。
     */
    private String generateTask(BizReportPlan plan, LocalDateTime triggerTime, boolean manual) {
        String period = calcPeriod(plan.getPeriodType(), triggerTime);
        String taskCode = buildTaskCode(plan.getId(), period);

        Long exists = taskMapper.selectCount(new LambdaQueryWrapper<BizReportTask>()
            .eq(BizReportTask::getTaskCode, taskCode));
        if (exists != null && exists > 0) {
            if (manual) {
                throw new BizException(BizCodeEnum.PLAN_TASK_EXISTS, "taskCode=" + taskCode);
            }
            return null;
        }

        List<Long> reportIds = planReportMapper.selectReportIdsByPlanId(plan.getId());
        if (reportIds == null || reportIds.isEmpty()) {
            throw new BizException(BizCodeEnum.PARAM_ERROR, "计划未配置填报表 planId=" + plan.getId());
        }

        BizReportTask task = new BizReportTask();
        task.setTaskCode(taskCode);
        task.setTaskName(buildTaskName(plan, triggerTime));
        task.setPeriod(period);
        task.setTriggerType("CRON");
        task.setCronExpr(plan.getCronExpr());
        task.setDeadline(calcDeadline(plan.getPeriodType(), triggerTime));
        task.setStatus(1);
        try {
            taskMapper.insert(task);
        } catch (DuplicateKeyException e) {
            // 并发生成时由 uk_task_code 兜底
            if (manual) {
                throw new BizException(BizCodeEnum.PLAN_TASK_EXISTS, "taskCode=" + taskCode);
            }
            return null;
        }
        taskReportMapper.insertBatch(task.getId(), reportIds);

        if (plan.getAutoPublish() != null && plan.getAutoPublish() == 1) {
            reportTaskService.publish(task.getId());
        }
        log.info("报送计划生成任务 planId={} taskCode={} period={} autoPublish={} manual={}",
            plan.getId(), taskCode, period, plan.getAutoPublish(), manual);
        return taskCode;
    }

    private void advanceNextGenerateTime(Long planId, String cronExpr, LocalDateTime now) {
        LocalDateTime next = parseCron(cronExpr).next(now);
        BizReportPlan update = new BizReportPlan();
        update.setId(planId);
        update.setNextGenerateTime(next);
        planMapper.updateById(update);
    }

    private BizReportPlan requirePlan(Long id) {
        BizReportPlan plan = planMapper.selectById(id);
        if (plan == null) {
            throw new BizException(BizCodeEnum.PLAN_NOT_FOUND, "id=" + id);
        }
        return plan;
    }

    private CronExpression parseCron(String cronExpr) {
        try {
            return CronExpression.parse(cronExpr);
        } catch (IllegalArgumentException e) {
            throw new BizException(BizCodeEnum.PARAM_ERROR, "执行计划表达式不合法 cronExpr=" + cronExpr);
        }
    }

    /**
     * 周期编码：MONTH → 202701，QUARTER → 2027Q1，YEAR → 2027
     */
    private String calcPeriod(String periodType, LocalDateTime time) {
        return switch (periodType) {
            case "MONTH" -> String.format("%04d%02d", time.getYear(), time.getMonthValue());
            case "QUARTER" -> time.getYear() + "Q" + ((time.getMonthValue() - 1) / 3 + 1);
            default -> String.valueOf(time.getYear());
        };
    }

    /**
     * 任务编码：RT{planId}_{period}，同计划同周期唯一
     */
    private String buildTaskCode(Long planId, String period) {
        return "RT" + planId + "_" + period;
    }

    /**
     * 任务名称：按周期类型拼中文，如 2027年1月月度快报 / 2027年一季度季度快报 / 2027年年度快报
     */
    private String buildTaskName(BizReportPlan plan, LocalDateTime time) {
        return switch (plan.getPeriodType()) {
            case "MONTH" -> time.getYear() + "年" + time.getMonthValue() + "月" + plan.getPlanName();
            case "QUARTER" -> time.getYear() + "年" + QUARTER_LABELS[(time.getMonthValue() - 1) / 3] + plan.getPlanName();
            default -> time.getYear() + "年" + plan.getPlanName();
        };
    }

    /**
     * 截止时间：该周期最后一天 18:00:00
     */
    private LocalDateTime calcDeadline(String periodType, LocalDateTime time) {
        return switch (periodType) {
            case "MONTH" -> {
                LocalDate lastDay = LocalDate.of(time.getYear(), time.getMonthValue(), 1)
                    .plusMonths(1).minusDays(1);
                yield lastDay.atTime(18, 0);
            }
            case "QUARTER" -> {
                int quarter = (time.getMonthValue() - 1) / 3 + 1;
                LocalDate lastDay = LocalDate.of(time.getYear(), quarter * 3, 1)
                    .plusMonths(1).minusDays(1);
                yield lastDay.atTime(18, 0);
            }
            default -> LocalDate.of(time.getYear(), 12, 31).atTime(18, 0);
        };
    }

    private PlanVO toVO(BizReportPlan plan) {
        PlanVO vo = new PlanVO();
        BeanUtils.copyProperties(plan, vo);
        vo.setPeriodTypeName(PeriodTypeEnum.descOf(plan.getPeriodType()));
        vo.setReportIds(planReportMapper.selectReportIdsByPlanId(plan.getId()));
        vo.setReportNames(planReportMapper.selectReportNamesByPlanId(plan.getId()));
        return vo;
    }
}
