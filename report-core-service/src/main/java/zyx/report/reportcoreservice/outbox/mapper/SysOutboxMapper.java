package zyx.report.reportcoreservice.outbox.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Update;
import zyx.report.reportcoreservice.outbox.entity.SysOutbox;

import java.time.LocalDateTime;

@Mapper
public interface SysOutboxMapper extends BaseMapper<SysOutbox> {

    @Update("""
        update sys_outbox set status = 1
                          where id = #{id} and status = 0
        """)
    int markSent(@Param("id") Long id);

    @Update("""
        update sys_outbox set retry_count = retry_count + 1,
                              next_retry_time = #{nextRetryTime}
                          where id = #{id} and status = 0
        """)
    int markFailed(@Param("id") Long id, @Param("nextRetryTime") LocalDateTime nextRetryTime);

    @Update("""
    update sys_outbox set status = 2
                      where id = #{id} and status = 0
    """)
    int markDead(@Param("id") Long id);

}
