package org.example.mall_tiny01.mbg.mapper;

import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.example.mall_tiny01.mbg.model.PmsStore;

import java.util.List;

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

    int updateLocation(@Param("id") Long id,
                       @Param("latitude") Double latitude,
                       @Param("longitude") Double longitude);
}
