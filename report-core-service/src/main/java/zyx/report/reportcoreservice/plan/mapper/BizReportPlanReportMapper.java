package zyx.report.reportcoreservice.plan.mapper;

import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

import java.util.List;

/**
 * 报送计划-填报表关联 Mapper（biz_report_plan_report）。
 */
@Mapper
public interface BizReportPlanReportMapper {

    /**
     * 批量保存计划勾选的填报表（insert ignore 依赖 uk_plan_report 幂等）
     */
    @Insert("""
        <script>
        insert ignore into biz_report_plan_report (plan_id, report_id)
        values
        <foreach collection="reportIds" item="reportId" separator=",">
            (#{planId}, #{reportId})
        </foreach>
        </script>
        """)
    int insertBatch(@Param("planId") Long planId, @Param("reportIds") List<Long> reportIds);

    @Select("""
        select report_id
          from biz_report_plan_report
         where plan_id = #{planId}
         order by id
        """)
    List<Long> selectReportIdsByPlanId(@Param("planId") Long planId);

    @Select("""
        select r.report_name
          from biz_report_plan_report pr
          join biz_report r on pr.report_id = r.id
         where pr.plan_id = #{planId}
         order by r.sort_no, r.id
        """)
    List<String> selectReportNamesByPlanId(@Param("planId") Long planId);
}
