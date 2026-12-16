package zyx.report.reportcoreservice.fill.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Update;
import zyx.report.reportcoreservice.fill.entity.BizFillData;

@Mapper
public interface BizFillDataMapper extends BaseMapper<BizFillData> {

    @Update("""
        update biz_fill_data
           set biz_status = #{to}, submit_time = now(), update_time = now()
         where id = #{id} and biz_status = #{from}
        """)
    int casStatus(@Param("id") Long id, @Param("from") int from, @Param("to") int to);


    @Update("""
        update biz_fill_data
           set process_instance_id = #{pi}, update_time = now()
         where id = #{id} and biz_status = 1
        """)
    int bindProcessInstance(@Param("id") Long id, @Param("pi") String pi);

}
