package zyx.report.reportcoreservice.task.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import org.apache.ibatis.annotations.Mapper;
import zyx.report.reportcoreservice.task.entity.BizReportTask;

/**
 * 上报任务 Mapper（MyBatis-Plus BaseMapper）。
 */
@Mapper
public interface BizReportTaskMapper extends BaseMapper<BizReportTask> {
}
