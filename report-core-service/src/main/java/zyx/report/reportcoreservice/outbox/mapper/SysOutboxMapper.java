package zyx.report.reportcoreservice.outbox.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Update;
import zyx.report.reportcoreservice.outbox.entity.SysOutbox;

import java.time.LocalDateTime;

@Mapper
public interface SysOutboxMapper extends BaseMapper<SysOutbox> {

    /**
     * 标记已发送（CAS）：仅 status=0（待发送）才允许改成 1，防止重复标记覆盖终态。
     */
    @Update("""
        update sys_outbox set status = 1
                          where id = #{id} and status = 0
        """)
    int markSent(@Param("id") Long id);

    /**
     * 标记临时失败：retry_count+1 并把下次重试时间推后（指数退避），状态仍保持 0 等待下次扫描。
     */
    @Update("""
        update sys_outbox set retry_count = retry_count + 1,
                              next_retry_time = #{nextRetryTime}
                          where id = #{id} and status = 0
        """)
    int markFailed(@Param("id") Long id, @Param("nextRetryTime") LocalDateTime nextRetryTime);

    /**
     * 标记废弃（CAS）：脏数据等永久失败直接置为 status=2，后续 selectPending 只扫 status=0，不再重试。
     */
    @Update("""
    update sys_outbox set status = 2
                      where id = #{id} and status = 0
    """)
    int markDead(@Param("id") Long id);

}
