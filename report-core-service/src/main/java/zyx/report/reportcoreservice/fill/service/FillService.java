package zyx.report.reportcoreservice.fill.service;


import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.flowable.engine.RuntimeService;
import org.flowable.engine.runtime.ProcessInstance;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import zyx.report.reportcoreservice.common.enums.BizCodeEnum;
import zyx.report.reportcoreservice.common.enums.BizStatus;
import zyx.report.reportcoreservice.common.enums.BizStatusTransitions;
import zyx.report.reportcoreservice.common.exception.BizException;
import zyx.report.reportcoreservice.fill.entity.BizFillData;
import zyx.report.reportcoreservice.fill.entity.BizFillItem;
import zyx.report.reportcoreservice.fill.mapper.BizFillDataMapper;
import zyx.report.reportcoreservice.fill.mapper.BizFillItemMapper;
import zyx.report.reportcoreservice.flow.FlowKeys;
import zyx.report.reportcoreservice.indicator.entity.BizIndicator;
import zyx.report.reportcoreservice.indicator.mapper.BizIndicatorMapper;

import java.util.*;
import java.util.stream.Collectors;


@Service
@Slf4j
@RequiredArgsConstructor
public class FillService {

    private final BizFillDataMapper fillDataMapper;
    private final BizFillItemMapper fillItemMapper;
    private final BizIndicatorMapper indicatorMapper;
    private final RuntimeService runtimeService;

    @Transactional(rollbackFor = Exception.class)
    public void submit(Long fillDataId, List<BizFillItem> items) {

        // ① 查当前状态
        BizFillData data = fillDataMapper.selectById(fillDataId);
        if (data == null) {
            throw new BizException(BizCodeEnum.FILL_DATA_NOT_FOUND, "id=" + fillDataId);
        }
        // ② 白名单校验：给人看的友好提示
        BizStatus from = BizStatus.of(data.getBizStatus());
        if (!BizStatusTransitions.canTransit(from, BizStatus.WAIT_APPROVE)) {
            throw new BizException(BizCodeEnum.STATUS_TRANSITION_DENIED,
                "当前状态 " + from.getDesc() + " 不允许提交");
        }

        validateItems(data.getReportId(), items);

        validateRequired(data.getReportId(), items);

        // ③ CAS：并发下的最终防线
        int rows = fillDataMapper.casStatus(fillDataId, from.getCode(), BizStatus.WAIT_APPROVE.getCode());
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

