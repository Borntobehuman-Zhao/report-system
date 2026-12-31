package zyx.report.reportfileservice.artifact.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Update;
import zyx.report.reportfileservice.artifact.entity.FileArtifact;

import java.time.LocalDateTime;

@Mapper
public interface FileArtifactMapper extends BaseMapper<FileArtifact> {


    @Update("""
        Update file_artifact set update_time = now()
                             where batch_no = #{batchNo}
                            and  status = 0
                            and update_time < #{threshold}
        """)
    int refreshStale(@Param("batchNo") String batchNo, @Param("threshold") LocalDateTime threshold);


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

    @Update("""
        update file_artifact set status=2, error_msg=#{errorMsg}, update_time=now()
                    where batch_no=#{batchNo} and status=0
        """)
    int markFailed(@Param("batchNo") String batchNo, @Param("errorMsg") String errorMsg);
}
