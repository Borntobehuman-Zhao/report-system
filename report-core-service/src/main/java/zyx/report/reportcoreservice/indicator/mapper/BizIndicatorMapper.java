package zyx.report.reportcoreservice.indicator.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import zyx.report.reportcoreservice.indicator.entity.BizIndicator;

import java.util.List;

/**
 * 指标字典 Mapper（树查询、按报表/父节点查询、编码唯一性校验等）。
 */
@Mapper
public interface BizIndicatorMapper extends BaseMapper<BizIndicator> {

    @Select("""
            select id, report_id, parent_id, indicator_code, indicator_name,
                   node_type, data_type, unit, decimal_places, sort_no,
                   is_required, is_sensitive, status, create_time, update_time
            from biz_indicator
            where report_id = #{reportId} and status = 1
            order by parent_id, sort_no
            """)
    List<BizIndicator> selectByReportOrdered(@Param("reportId") Long reportId);

    /** 查某报表下所有"必填 + 叶子 + 启用"的指标 ID */
    @Select("""
        select id from biz_indicator
         where report_id = #{reportId}
           and is_required = 1
           and node_type = 2
           and status = 1
        """)
    List<Long> selectRequiredIdsByReport(@Param("reportId") Long reportId);

}
