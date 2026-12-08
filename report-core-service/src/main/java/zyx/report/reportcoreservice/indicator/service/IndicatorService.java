package zyx.report.reportcoreservice.indicator.service;


import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.BeanUtils;
import org.springframework.stereotype.Service;
import zyx.report.reportcoreservice.indicator.dto.IndicatorNode;
import zyx.report.reportcoreservice.indicator.entity.BizIndicator;
import zyx.report.reportcoreservice.indicator.mapper.BizIndicatorMapper;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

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

    public List<IndicatorNode> selectTree(Long reportId) {
        List<IndicatorNode> nodes = indicatorMapper.selectByReportOrdered(reportId)
                .stream().map(IndicatorService::toNode).toList();

        // parent_id 在库里 NOT NULL DEFAULT 0，可直接和 0 比较
        Map<Long, List<IndicatorNode>> byParent = nodes.stream()
                .filter(node -> node.getParentId() != 0)
                .collect(Collectors.groupingBy(IndicatorNode::getParentId,
                        LinkedHashMap::new, Collectors.toList()));

        List<IndicatorNode> roots = new ArrayList<>();
        for (IndicatorNode n : nodes) {
            if (n.getParentId() == 0) {
                n.setChildren(byParent.getOrDefault(n.getId(), List.of()));
                roots.add(n);
            }
        }
        return roots;
    }

    //将BizIndicator转换为IndicatorNode
    private static IndicatorNode toNode(BizIndicator entity) {
        IndicatorNode node = new IndicatorNode();
        BeanUtils.copyProperties(entity, node);
        return node;
    }
}
