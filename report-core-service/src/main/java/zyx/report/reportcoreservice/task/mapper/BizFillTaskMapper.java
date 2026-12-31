package zyx.report.reportcoreservice.task.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import zyx.report.reportcoreservice.task.entity.BizFillTask;

import java.time.LocalDateTime;

/**
 * 填报任务 Mapper（创建任务时批量生成各报表的填报任务）。
 */
@Mapper
public interface BizFillTaskMapper extends BaseMapper<BizFillTask> {

    /**
     * 按"启用的报表"批量派生填报任务。
     * on duplicate key update 保证幂等：重复发布不重复插入。
     */
    @Insert("""
        insert into biz_fill_task (report_task_id, report_id, deadline, status)
        select #{reportTaskId}, r.id, #{deadline}, 1
          from biz_report r
         where r.status = 1
        on duplicate key update report_task_id = report_task_id
        """)
    int deriveFillTasks(@Param("reportTaskId") Long reportTaskId,
                        @Param("deadline") LocalDateTime deadline);
}
