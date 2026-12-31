package zyx.report.reportfileservice.artifact.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Update;
import zyx.report.reportfileservice.artifact.entity.FileArtifact;

import java.time.LocalDateTime;

@Mapper
public interface FileArtifactMapper extends BaseMapper<FileArtifact> {

    /**
     * 超时接管（CAS）：只有仍处于处理中(0) 且 update_time 早于 threshold 的记录才把 update_time 刷成 now()。
     * 返回 1 表示抢到接管权，0 表示被别人抢先接管或状态已变。
     */
    @Update("""
        Update file_artifact set update_time = now()
                             where batch_no = #{batchNo}
                            and  status = 0
                            and update_time < #{threshold}
        """)
    int refreshStale(@Param("batchNo") String batchNo, @Param("threshold") LocalDateTime threshold);


    /**
     * 成功回写（CAS）：仅当记录还是处理中(0) 时才改成成功(1)，
     * 写入 object_key / file_name / file_size / md5，并清空 error_msg。
     * 带 status=0 条件是为了防止超时被接管后旧线程回写覆盖新状态。
     */
    @Update("""
        update file_artifact set status=1, object_key=#{objectKey}, file_name=#{fileName},
                    file_size=#{fileSize}, md5=#{md5}, error_msg=NULL, update_time=now()
                    where batch_no=#{batchNo} and status=0
        """)
    int markSuccess(@Param("batchNo") String batchNo,
                    @Param("objectKey") String objectKey,
                    @Param("fileName") String fileName,
                    @Param("fileSize") long fileSize,
                    @Param("md5") String md5);

    /**
     * 失败回写（CAS）：仅当记录还是处理中(0) 时才改成失败(2) 并写 error_msg。
     * 失败态允许后续消息重投时被 claim 的 FAILED→PROCESSING 分支重新认领。
     */
    @Update("""
        update file_artifact set status=2, error_msg=#{errorMsg}, update_time=now()
                    where batch_no=#{batchNo} and status=0
        """)
    int markFailed(@Param("batchNo") String batchNo, @Param("errorMsg") String errorMsg);
}
