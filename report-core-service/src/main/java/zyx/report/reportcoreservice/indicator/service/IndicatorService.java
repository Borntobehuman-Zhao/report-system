package zyx.report.reportcoreservice.indicator.service;

import com.baomidou.mybatisplus.core.conditions.Wrapper;
import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import zyx.report.reportcoreservice.indicator.entity.BizIndicator;
import zyx.report.reportcoreservice.indicator.mapper.BizIndicatorMapper;

import java.util.List;

@Slf4j
@Service
@RequiredArgsConstructor
public class IndicatorService {
    private final BizIndicatorMapper indicatorMapper;

    public List<BizIndicator> selectByReport(Long reportId) {
        return indicatorMapper.selectList(
                Wrappers.<BizIndicator>lambdaQuery()
                        .eq(BizIndicator::getReportId, reportId)
                        .orderByAsc(BizIndicator::getParentId)
                        .orderByAsc(BizIndicator::getSortNo));
    }
}
