package zyx.report.reportcoreservice.fill.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import org.apache.ibatis.annotations.Delete;
import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import zyx.report.reportcoreservice.fill.entity.BizFillItem;

import java.util.List;

/**
 * 填报明细 Mapper（MyBatis-Plus BaseMapper，按 fill_data_id 查询/删除/插入明细）。
 */
@Mapper
public interface BizFillItemMapper extends BaseMapper<BizFillItem> {

    @Delete("delete from biz_fill_item where fill_data_id = #{fillDataId}")
    int deleteByFillDataId(@Param("fillDataId") Long fillDataId);

    @Insert("""
        <script>
        insert into biz_fill_item (fill_data_id, indicator_id, `value`)
        values
        <foreach collection="items" item="it" separator=",">
            (#{it.fillDataId}, #{it.indicatorId}, #{it.value})
        </foreach>
        </script>
        """)
    int insertBatch(@Param("items") List<BizFillItem> items);
}
