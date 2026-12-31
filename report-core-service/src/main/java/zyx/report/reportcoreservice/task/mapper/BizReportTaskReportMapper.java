package zyx.report.reportcoreservice.task.mapper;

import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

import java.util.List;

/**
 * 上报任务-填报表关联 Mapper（biz_report_task_report）：
 * 记录下发任务时勾选的填报表，发布时只按勾选结果派生填报任务与填报数据。
 */
@Mapper
public interface BizReportTaskReportMapper {

    /**
     * 批量保存任务勾选的填报表；insert ignore 依赖 uk_task_report 幂等
     */
    @Insert("""
        <script>
        insert ignore into biz_report_task_report (report_task_id, report_id)
        values
        <foreach collection="reportIds" item="reportId" separator=",">
            (#{reportTaskId}, #{reportId})
        </foreach>
        </script>
        """)
    int insertBatch(@Param("reportTaskId") Long reportTaskId, @Param("reportIds") List<Long> reportIds);

    /**
     * 查任务勾选的填报表 ID 列表（编辑回显/前端展示用）
     */
    @Select("""
        select report_id
          from biz_report_task_report
         where report_task_id = #{reportTaskId}
         order by id
        """)
    List<Long> selectReportIdsByTaskId(@Param("reportTaskId") Long reportTaskId);

    /**
     * 查任务勾选的填报表名称（按报表 sort_no 排序，前端列表/详情展示用）
     */
    @Select("""
        select r.report_name
          from biz_report_task_report tr
          join biz_report r on tr.report_id = r.id
         where tr.report_task_id = #{reportTaskId}
         order by r.sort_no, r.id
        """)
    List<String> selectReportNamesByTaskId(@Param("reportTaskId") Long reportTaskId);
}
