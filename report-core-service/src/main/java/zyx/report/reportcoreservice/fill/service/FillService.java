package zyx.report.reportcoreservice.fill.service;


import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.flowable.engine.RuntimeService;
import org.flowable.engine.TaskService;
import org.flowable.engine.runtime.ProcessInstance;
import org.flowable.task.api.Task;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import zyx.report.reportcoreservice.common.enums.BizCodeEnum;
import zyx.report.reportcoreservice.common.enums.BizStatus;
import zyx.report.reportcoreservice.common.enums.BizStatusTransitions;
import zyx.report.common.exception.BizException;
import zyx.report.reportcoreservice.fill.dto.FillDataVO;
import zyx.report.reportcoreservice.fill.dto.FillDetailVO;
import zyx.report.reportcoreservice.fill.dto.FillItemVO;
import zyx.report.reportcoreservice.fill.dto.TodoVO;
import zyx.report.reportcoreservice.fill.entity.BizFillData;
import zyx.report.reportcoreservice.fill.entity.BizFillItem;
import zyx.report.reportcoreservice.fill.mapper.BizFillDataMapper;
import zyx.report.reportcoreservice.fill.mapper.BizFillItemMapper;
import zyx.report.reportcoreservice.flow.FlowKeys;
import zyx.report.reportcoreservice.indicator.entity.BizIndicator;
import zyx.report.reportcoreservice.indicator.mapper.BizIndicatorMapper;
import zyx.report.reportcoreservice.report.entity.BizReport;
import zyx.report.reportcoreservice.report.mapper.BizReportMapper;

import java.util.*;
import java.util.stream.Collectors;


import static zyx.report.reportcoreservice.common.enums.BizStatus.*;


/**
 * 填报业务服务：填报提交/修改、审批通过/退回、待办查询，负责状态机校验、CAS 状态更新与 Flowable 流程流转的衔接。
 */
@Service
@Slf4j
@RequiredArgsConstructor
public class FillService {

    private final BizFillDataMapper fillDataMapper;
    private final BizFillItemMapper fillItemMapper;
    private final BizIndicatorMapper indicatorMapper;
    private final RuntimeService runtimeService;
    private final TaskService taskService;
    private final BizReportMapper reportMapper;

    @Transactional(rollbackFor = Exception.class)
    public void submit(Long fillDataId, List<BizFillItem> items) {

        // ① 查当前状态
        BizFillData data = fillDataMapper.selectById(fillDataId);
        if (data == null) {
            throw new BizException(BizCodeEnum.FILL_DATA_NOT_FOUND, "id=" + fillDataId);
        }
        // ② 白名单校验：给人看的友好提示
        BizStatus from = of(data.getBizStatus());
        if (!BizStatusTransitions.canTransit(from, WAIT_APPROVE)) {
            throw new BizException(BizCodeEnum.STATUS_TRANSITION_DENIED,
                "当前状态 " + from.getDesc() + " 不允许提交");
        }

        validateItems(data.getReportId(), items);

        validateRequired(data.getReportId(), items);

        // ③ CAS：并发下的最终防线
        int rows = fillDataMapper.casStatus(fillDataId, from.getCode(), WAIT_APPROVE.getCode());
        if (rows == 0) {
            throw new BizException(BizCodeEnum.STATUS_TRANSITION_DENIED, "并发冲突，请重试");
        }

        //启动流程
        ProcessInstance processInstance = runtimeService.startProcessInstanceByKey(
            FlowKeys.FILL_APPROVAL,
            String.valueOf(fillDataId),
            Map.of(FlowKeys.VAR_FILL_DATA_ID, fillDataId));

        //回写流程id
        fillDataMapper.bindProcessInstance(fillDataId, processInstance.getId());


        // ④ 写明细：先删后插，保证重复提交不会撞唯一键
        fillItemMapper.deleteByFillDataId(fillDataId);
        for (BizFillItem item : items) {
            item.setFillDataId(fillDataId);
        }
        fillItemMapper.insertBatch(items);
    }


    public void transitAfterApprove(Long fillDataId, boolean pass) {
        int rows = 0;
        if (pass) {
            rows = fillDataMapper.casStatus(fillDataId, WAIT_APPROVE.getCode(), WAIT_REPORT.getCode());
        } else {
            rows = fillDataMapper.casStatus(fillDataId, WAIT_APPROVE.getCode(), RETURNED.getCode());
        }
        if (rows == 0) {
            log.warn("状态修改不成功 fillDataId= {}  pass= {}", fillDataId, pass);
        }
    }

    @Transactional(rollbackFor = Exception.class)
    public void approve(Long fillDataId, boolean pass) {
        BizFillData data = fillDataMapper.selectById(fillDataId);
        if (data == null) {
            throw new BizException(BizCodeEnum.FILL_DATA_NOT_FOUND, "填报记录不存在  fillDataId= " + fillDataId);
        }
        if (data.getBizStatus() != WAIT_APPROVE.getCode()) {
            throw new BizException(BizCodeEnum.STATUS_TRANSITION_DENIED, "当前状态不允许审批  fillDataId= " + fillDataId);
        }
        if (data.getProcessInstanceId() == null) {
            throw new BizException(BizCodeEnum.PROCESS_NOT_STARTED, "对应流程没有启动  fillDataId= " + fillDataId);
        }
        Task task = taskService.createTaskQuery().processInstanceId(data.getProcessInstanceId()).singleResult();
        if (task == null) {
            throw new BizException(BizCodeEnum.APPROVAL_TASK_NOT_FOUND, "待办任务不存在  fillDataId= " + fillDataId);
        }
        taskService.complete(task.getId(), Map.of(FlowKeys.VAR_PASS, pass));
    }


    public List<TodoVO> listTodo(String assignee) {

        List<Task> taskList = taskService.createTaskQuery().taskAssignee(assignee).orderByTaskCreateTime().desc().list();

        if (taskList.isEmpty()) {
            return List.of();
        }

        Map<String, Long> fillDataIdByTask = new HashMap<>();
        for (Task task : taskList) {
            ProcessInstance pi = runtimeService.createProcessInstanceQuery()
                .processInstanceId(task.getProcessInstanceId()).singleResult();
            String key = pi == null ? null : pi.getBusinessKey();
            if (key != null && key.matches("\\d+")) {
                fillDataIdByTask.put(task.getId(), Long.valueOf(key));
            }
        }
        if (fillDataIdByTask.isEmpty()) {
            return List.of();
        }

        Map<Long, BizFillData> dataById = fillDataMapper.selectByIds(fillDataIdByTask.values())
            .stream().collect(Collectors.toMap(BizFillData::getId, e -> e));

        List<Long> reportIds = dataById.values().stream()
            .map(BizFillData::getReportId).distinct().toList();
        Map<Long, BizReport> reportById = reportMapper.selectByIds(reportIds)
            .stream().collect(Collectors.toMap(BizReport::getId, e -> e));

        List<TodoVO> result = new ArrayList<>();
        for (Task task : taskList) {
            Long fillDataId = fillDataIdByTask.get(task.getId());
            BizFillData data = fillDataId == null ? null : dataById.get(fillDataId);
            if (data == null) {
                continue;
            }
            TodoVO vo = new TodoVO();
            vo.setTaskId(task.getId());
            vo.setTaskName(task.getName());
            vo.setFillDataId(fillDataId);                 // ← getId() 不是 getFillTaskId()
            vo.setBizStatus(data.getBizStatus());
            vo.setSubmitTime(data.getSubmitTime());
            BizReport report = reportById.get(data.getReportId());
            vo.setReportName(report == null ? null : report.getReportName());
            result.add(vo);
        }
        return result;
    }


    /**
     * 填报数据列表（前端填报页/上报页用）：按 id 升序返回全部填报数据，并补充报表名称。
     */
    public List<FillDataVO> listFillData() {
        List<BizFillData> dataList = fillDataMapper.selectList(
            new LambdaQueryWrapper<BizFillData>().orderByAsc(BizFillData::getId));
        if (dataList.isEmpty()) {
            return List.of();
        }
        // 一次查出所有涉及的报表，避免循环里逐条查报表（N+1）
        List<Long> reportIds = dataList.stream()
            .map(BizFillData::getReportId).filter(Objects::nonNull).distinct().toList();
        Map<Long, BizReport> reportById = reportIds.isEmpty() ? Map.of()
            : reportMapper.selectByIds(reportIds).stream()
                .collect(Collectors.toMap(BizReport::getId, e -> e));

        List<FillDataVO> result = new ArrayList<>(dataList.size());
        for (BizFillData data : dataList) {
            FillDataVO vo = new FillDataVO();
            vo.setId(data.getId());
            vo.setReportId(data.getReportId());
            BizReport report = data.getReportId() == null ? null : reportById.get(data.getReportId());
            vo.setReportName(report == null ? null : report.getReportName());
            vo.setBizStatus(data.getBizStatus());
            vo.setSubmitTime(data.getSubmitTime());
            vo.setUpdateTime(data.getUpdateTime());
            result.add(vo);
        }
        return result;
    }

    /**
     * 填报数据详情（前端回填用）：主表信息 + 已有明细；记录不存在抛业务异常。
     */
    public FillDetailVO getFillDetail(Long fillDataId) {
        BizFillData data = fillDataMapper.selectById(fillDataId);
        if (data == null) {
            throw new BizException(BizCodeEnum.FILL_DATA_NOT_FOUND, "id=" + fillDataId);
        }
        BizReport report = data.getReportId() == null ? null : reportMapper.selectById(data.getReportId());
        List<FillItemVO> items = fillItemMapper.selectList(
                new LambdaQueryWrapper<BizFillItem>().eq(BizFillItem::getFillDataId, fillDataId))
            .stream().map(item -> {
                FillItemVO vo = new FillItemVO();
                vo.setIndicatorId(item.getIndicatorId());
                vo.setValue(item.getValue());
                return vo;
            }).toList();

        FillDetailVO vo = new FillDetailVO();
        vo.setId(data.getId());
        vo.setReportId(data.getReportId());
        vo.setReportName(report == null ? null : report.getReportName());
        vo.setBizStatus(data.getBizStatus());
        vo.setSubmitTime(data.getSubmitTime());
        vo.setItems(items);
        return vo;
    }

    /**
     * 明细里的指标必须属于本报表、是叶子、未停用
     *
     * @param reportId
     * @param items
     */
    private void validateItems(Long reportId, List<BizFillItem> items) {

        List<Long> indicatorIdList = items.stream()
            .map(BizFillItem::getIndicatorId)
            .filter(Objects::nonNull)
            .distinct()
            .toList();

        if (indicatorIdList.isEmpty()) {
            return;
        }

        List<BizIndicator> bizIndicatorList = indicatorMapper.selectList(new LambdaQueryWrapper<BizIndicator>()
            .in(BizIndicator::getId, indicatorIdList));


        if (bizIndicatorList.size() != indicatorIdList.size()) {
            throw new BizException(BizCodeEnum.PARAM_ERROR, "存在无效的指标ID");
        }

        bizIndicatorList.forEach(e -> {
            if (!e.getReportId().equals(reportId)) {
                throw new BizException(BizCodeEnum.PARAM_ERROR, "指标不属于本报表 id=" + e.getId());
            }
            if (e.getNodeType() != 2L) {
                throw new BizException(BizCodeEnum.PARAM_ERROR, "指标不是叶子节点 id=" + e.getId());
            }
            if (e.getStatus() != 1L) {
                throw new BizException(BizCodeEnum.PARAM_ERROR, "指标已停用 id=" + e.getId());
            }
        });
    }


    private void validateRequired(Long reportId, List<BizFillItem> items) {

        List<Long> list = indicatorMapper.selectRequiredIdsByReport(reportId);

        Set<Long> indicatorIdList = items.stream()
            .map(BizFillItem::getIndicatorId)
            .filter(Objects::nonNull)
            .collect(Collectors.toSet());

        List<Long> diff = list.stream()
            .filter(e -> !indicatorIdList.contains(e)).toList();

        if (!diff.isEmpty()) {
            throw new BizException(BizCodeEnum.PARAM_ERROR, "指标缺失，请保证必填项不为空" + diff);
        }
    }
}

