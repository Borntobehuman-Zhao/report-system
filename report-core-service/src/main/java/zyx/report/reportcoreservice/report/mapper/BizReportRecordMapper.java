package zyx.report.reportcoreservice.report.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Update;
import zyx.report.reportcoreservice.report.entity.BizReportRecord;

import java.time.LocalDateTime;

/**
 * 上报批次 Mapper：含超时补偿 CAS 接管 refreshStale 与状态 CAS 更新。
 */
@Mapper
public interface BizReportRecordMapper extends BaseMapper<BizReportRecord> {

    @Update("""
        update biz_report_record set update_time = now()
                                where  batch_no = #{batchNo}
                                and report_status = 0
                                and update_time < #{threshold}
        """)
    int refreshStale(@Param("batchNo") String batchNo, @Param("threshold") LocalDateTime threshold);

    @Update("""
        update biz_report_record set update_time = now(),report_status = #{to}
                                where  batch_no = #{batchNo} and report_status = #{from}
        """)
    int casReportStatus(@Param("batchNo") String batchNo, @Param("from") int from, @Param("to") int to);

    /**
     * 回调结果 CAS 更新（W5D6）：只有当前仍是处理中(from=0) 才能改成成功(1)/失败(2)，
     * 同时写入 file_url（成功）或 error_msg（失败），另一字段显式置空。
     */
    @Update("""
        update biz_report_record
           set report_status = #{to},
               file_url = #{fileUrl},
               error_msg = #{errorMsg},
               update_time = now()
         where batch_no = #{batchNo} and report_status = #{from}
        """)
    int casResult(@Param("batchNo") String batchNo,
                  @Param("from") int from,
                  @Param("to") int to,
                  @Param("fileUrl") String fileUrl,
                  @Param("errorMsg") String errorMsg);
}
