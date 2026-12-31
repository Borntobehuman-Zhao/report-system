package zyx.report.reportcoreservice.fill.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Update;
import zyx.report.reportcoreservice.fill.entity.BizFillData;

import java.util.List;

/**
 * 填报数据 Mapper：含 CAS 更新业务状态的条件 SQL，防止并发覆盖。
 */
@Mapper
public interface BizFillDataMapper extends BaseMapper<BizFillData> {

    @Update("""
        update biz_fill_data
        set biz_status = #{to},
        submit_time = if(#{to} = 1, now(), submit_time),
        update_time = now()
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
