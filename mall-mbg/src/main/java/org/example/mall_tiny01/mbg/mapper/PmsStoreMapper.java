package org.example.mall_tiny01.mbg.mapper;

import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.example.mall_tiny01.mbg.model.PmsStore;

import java.util.List;
import java.util.Map;

@Mapper
public interface PmsStoreMapper {

    int insert(PmsStore record);

    int insertSelective(PmsStore record);

    PmsStore selectByPrimaryKey(Long id);

    int updateByPrimaryKeySelective(PmsStore record);

    int updateByPrimaryKey(PmsStore record);

    int deleteByPrimaryKey(Long id);

    List<PmsStore> selectAll();

    List<PmsStore> selectByStatus(@Param("status") Integer status);

    /**
     * 根据商品ID列表查对应门店的地址文本（单列去重）。
     */
    List<Map<String, Object>> selectStoresByProductIds(@Param("productIds") List<Long> productIds);
}
