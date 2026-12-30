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
}
