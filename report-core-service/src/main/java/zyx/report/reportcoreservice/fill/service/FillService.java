package zyx.report.reportcoreservice.fill.service;


import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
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

import java.util.List;

@Service
@Slf4j
@RequiredArgsConstructor
public class FillService {

    private final BizFillDataMapper fillDataMapper;
    private final BizFillItemMapper fillItemMapper;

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

        // ③ 写明细：先删后插，保证重复提交不会撞唯一键
        fillItemMapper.deleteByFillDataId(fillDataId);
        for (BizFillItem item : items) {
            item.setFillDataId(fillDataId);
        }
        fillItemMapper.insertBatch(items);

        // ④ CAS：并发下的最终防线
        int rows = fillDataMapper.casStatus(fillDataId, from.getCode(), BizStatus.WAIT_APPROVE.getCode());
        if (rows == 0) {
            throw new BizException(BizCodeEnum.STATUS_TRANSITION_DENIED, "并发冲突，请重试");
        }
    }

    public void wrongOuter(Long id, List<BizFillItem> items) {
        wrongInner(id, items);          // this 调用，绕过代理
    }

    @Transactional(rollbackFor = Exception.class)
    public void wrongInner(Long id, List<BizFillItem> items) {
        fillItemMapper.deleteByFillDataId(id);
        fillItemMapper.insertBatch(items);
        throw new RuntimeException("故意失败");
    }
}

