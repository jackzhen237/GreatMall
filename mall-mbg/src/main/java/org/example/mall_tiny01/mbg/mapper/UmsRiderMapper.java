package org.example.mall_tiny01.mbg.mapper;

import org.apache.ibatis.annotations.Param;
import org.example.mall_tiny01.mbg.model.UmsRider;

import java.util.List;

public interface UmsRiderMapper {

    int deleteByPrimaryKey(Long id);

    int insert(UmsRider row);

    int insertSelective(UmsRider row);

    UmsRider selectByPrimaryKey(Long id);

    int updateByPrimaryKeySelective(UmsRider row);

    int updateByPrimaryKey(UmsRider row);

    /** 根据手机号查询 */
    UmsRider selectByPhone(@Param("phone") String phone);

    /** 查询所有在职骑手 */
    List<UmsRider> selectAllActive();
}
