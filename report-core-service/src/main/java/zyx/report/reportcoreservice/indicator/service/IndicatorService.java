package zyx.report.reportcoreservice.indicator.service;


import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.BeanUtils;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import zyx.report.reportcoreservice.common.enums.BizCodeEnum;
import zyx.report.common.exception.BizException;
import zyx.report.reportcoreservice.indicator.dto.IndicatorNode;
import zyx.report.reportcoreservice.indicator.dto.IndicatorSaveDTO;
import zyx.report.reportcoreservice.indicator.entity.BizIndicator;
import zyx.report.reportcoreservice.indicator.mapper.BizIndicatorMapper;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

/**
 * 指标字典业务服务：树构建、新增/修改校验（父节点存在、编码同级唯一、防环）与持久化。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class IndicatorService {

    private final BizIndicatorMapper indicatorMapper;

    private static final int MAX_DEPTH = 8;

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

        Map<Long, List<IndicatorNode>> byParent = nodes.stream()
            .filter(node -> node.getParentId() != 0L)
            .collect(Collectors.groupingBy(IndicatorNode::getParentId,
                LinkedHashMap::new, Collectors.toList()));

        // 第一步：所有节点都挂 children，叶子得到空列表而不是 null
        for (IndicatorNode node : nodes) {
            node.setChildren(byParent.getOrDefault(node.getId(), List.of()));
        }

        // 第二步：挑出根节点（顺序沿用 SQL 的 parent_id, sort_no）
        List<IndicatorNode> roots = new ArrayList<>();
        for (IndicatorNode node : nodes) {
            if (node.getParentId() == 0L) {
                roots.add(node);
            }
        }
        return roots;
    }

    @Transactional(rollbackFor = Exception.class)
    public Long create(IndicatorSaveDTO dto) {
        validateParent(dto.getReportId(), dto.getParentId());
        validateDepth(dto.getParentId());
        BizIndicator entity = toEntity(dto);
        entity.setStatus(1);
        try {
            indicatorMapper.insert(entity);
        } catch (DuplicateKeyException e) {
            throw new BizException(BizCodeEnum.INDICATOR_CODE_REPEAT,
                "reportId=" + dto.getReportId() + ", code=" + dto.getIndicatorCode());
        }
        return entity.getId();
    }

    @Transactional(rollbackFor = Exception.class)
    public void update(IndicatorSaveDTO dto) {
        BizIndicator exist = indicatorMapper.selectById(dto.getId());
        if (exist == null) {
            throw new BizException(BizCodeEnum.INDICATOR_NOT_FOUND, "id=" + dto.getId());
        }
        validateParent(dto.getReportId(), dto.getParentId());
        validateDepth(dto.getParentId());
        validateAcyclic(dto.getId(), dto.getParentId());
        BizIndicator entity = toEntity(dto);
        try {
            indicatorMapper.updateById(entity);
        } catch (DuplicateKeyException e) {
            throw new BizException(BizCodeEnum.INDICATOR_CODE_REPEAT, "编码冲突");
        }
    }

    /**
     * 停用，不做物理删除：biz_fill_item 里可能已有引用
     */
    @Transactional(rollbackFor = Exception.class)
    public void disable(Long id) {
        BizIndicator exist = indicatorMapper.selectById(id);
        if (exist == null) {
            throw new BizException(BizCodeEnum.INDICATOR_NOT_FOUND, "id=" + id);
        }
        indicatorMapper.update(null, Wrappers.<BizIndicator>lambdaUpdate()
            .eq(BizIndicator::getId, id)
            .set(BizIndicator::getStatus, 0));
    }

    public BizIndicator detail(Long id) {
        BizIndicator entity = indicatorMapper.selectById(id);
        if (entity == null) {
            throw new BizException(BizCodeEnum.INDICATOR_NOT_FOUND, "id=" + id);
        }
        return entity;
    }

    /**
     * 父节点必须存在、同报表、且是分组节点 —— 否则会产生"孤儿"节点，在树里静默消失
     */
    private void validateParent(Long reportId, Long parentId) {
        if (parentId == null || parentId == 0L) {
            return;
        }
        BizIndicator parent = indicatorMapper.selectById(parentId);
        if (parent == null) {
            throw new BizException(BizCodeEnum.PARAM_ERROR, "父节点不存在");
        }
        if (!parent.getReportId().equals(reportId)) {
            throw new BizException(BizCodeEnum.PARAM_ERROR, "父节点不属于同一张报表");
        }
        if (parent.getNodeType() != 1) {
            throw new BizException(BizCodeEnum.PARAM_ERROR, "只能挂在分组节点下");
        }
    }


    private void validateDepth(Long parentId) {
        int depth = 0;
        Long cursor = parentId;
        while (cursor != null && !cursor.equals(0L)) {
            depth++;
            BizIndicator b1 = indicatorMapper.selectById(cursor);
            if (b1 == null) {
                throw new BizException(BizCodeEnum.PARAM_ERROR, "指标层级数据异常，parentId=" + cursor);
            }
            cursor = b1.getParentId();
        }
        if (depth >= MAX_DEPTH) {
            throw new BizException(BizCodeEnum.PARAM_ERROR, "指标嵌套上限8层了");
        }
    }

    private void validateAcyclic(Long id, Long newParentId) {

        while (!newParentId.equals(0L)) {

            if (id.equals(newParentId)) {
                throw new BizException(BizCodeEnum.PARAM_ERROR, "A-B-A循环树了");
            }
            BizIndicator bizIndicator = indicatorMapper.selectById(newParentId);
            if (bizIndicator == null) {
                throw new BizException(BizCodeEnum.PARAM_ERROR, "指标层级数据异常, newParentId=" + newParentId);
            }
            newParentId = bizIndicator.getParentId();

        }
    }

    //将BizIndicator转换为IndicatorNode
    private static IndicatorNode toNode(BizIndicator entity) {
        IndicatorNode node = new IndicatorNode();
        BeanUtils.copyProperties(entity, node);
        return node;
    }

    /**
     * IndicatorSaveDTO → BizIndicator，只复制同名字段
     */
    private static BizIndicator toEntity(IndicatorSaveDTO dto) {
        BizIndicator entity = new BizIndicator();
        BeanUtils.copyProperties(dto, entity);
        return entity;
    }
}

