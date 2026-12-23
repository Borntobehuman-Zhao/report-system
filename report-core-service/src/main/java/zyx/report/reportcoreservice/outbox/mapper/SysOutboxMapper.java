package zyx.report.reportcoreservice.outbox.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import org.apache.ibatis.annotations.Mapper;
import zyx.report.reportcoreservice.outbox.entity.SysOutbox;

@Mapper
public interface SysOutboxMapper extends BaseMapper<SysOutbox> {
}
