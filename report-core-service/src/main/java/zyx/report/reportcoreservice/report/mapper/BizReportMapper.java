package zyx.report.reportcoreservice.report.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import org.apache.ibatis.annotations.Mapper;
import zyx.report.reportcoreservice.report.entity.BizReport;

/**
 * 报表定义 Mapper（MyBatis-Plus BaseMapper）。
 */
@Mapper
public interface BizReportMapper extends BaseMapper<BizReport> {
}
