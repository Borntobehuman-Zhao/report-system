package zyx.report.reportcoreservice.fill.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import org.apache.ibatis.annotations.Delete;
import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import zyx.report.reportcoreservice.fill.entity.BizFillItem;
import zyx.report.reportcoreservice.report.dto.ReportItemVO;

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

    /**
     * 内部接口回查 payload 用：按 fill_data_id 关联指标字典，返回指标编码(code)与填报值(value)。
     * 按指标 sort_no 排序，保证生成的 XML 中指标顺序稳定。
     */
    @Select("""
        select i.indicator_code as code, fi.`value` as `value`
          from biz_fill_item fi
          join biz_indicator i on fi.indicator_id = i.id
         where fi.fill_data_id = #{fillDataId}
         order by i.sort_no, i.id
        """)
    List<ReportItemVO> selectPayloadItems(@Param("fillDataId") Long fillDataId);
}
