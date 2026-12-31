package zyx.report.reportcoreservice.fill.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Update;
import zyx.report.reportcoreservice.fill.dto.FillDataVO;
import zyx.report.reportcoreservice.fill.entity.BizFillData;

import java.util.List;

/**
 * 填报数据 Mapper：含 CAS 更新业务状态的条件 SQL，防止并发覆盖。
 */
@Mapper
public interface BizFillDataMapper extends BaseMapper<BizFillData> {

    @Update("""
        update biz_fill_data
        set biz_status = #{to},
        submit_time = if(#{to} = 1, now(), submit_time),
        update_time = now()
        where id = #{id} and biz_status = #{from}
        """)
    int casStatus(@Param("id") Long id, @Param("from") int from, @Param("to") int to);


    @Update("""
        update biz_fill_data
           set process_instance_id = #{pi}, update_time = now()
         where id = #{id} and biz_status = 1
        """)
    int bindProcessInstance(@Param("id") Long id, @Param("pi") String pi);

    /**
     * 发布上报任务时，为每个派生出来的填报任务生成一条填报数据（单主体 org_id=1，状态待填报 0）。
     * 用 insert ignore 依赖 uk_task_org(fill_task_id, org_id) 保证幂等：重复发布不会产生重复填报数据。
     * 报表与指标的关联不在这里：指标属于报表模板（biz_indicator.report_id），填报时按 report_id 加载。
     */
    @Insert("""
        insert ignore into biz_fill_data (fill_task_id, report_id, org_id, biz_status, version)
        select ft.id, ft.report_id, 1, 0, 0
          from biz_fill_task ft
         where ft.report_task_id = #{reportTaskId}
        """)
    int deriveFillData(@Param("reportTaskId") Long reportTaskId);

    /**
     * 填报数据列表（前端填报管理/上报管理用）：
     * 关联报表、填报任务、上报任务，带出报表名称、任务名称、周期，方便区分不同周期下的同一张报表。
     */
    @Select("""
        select fd.id            as id,
               fd.report_id     as reportId,
               r.report_name    as reportName,
               rt.task_name     as taskName,
               rt.period        as period,
               fd.biz_status    as bizStatus,
               fd.submit_time   as submitTime,
               fd.update_time   as updateTime
          from biz_fill_data fd
          left join biz_report r on fd.report_id = r.id
          left join biz_fill_task ft on fd.fill_task_id = ft.id
          left join biz_report_task rt on ft.report_task_id = rt.id
         order by fd.id asc
        """)
    List<FillDataVO> selectFillDataList();
}
