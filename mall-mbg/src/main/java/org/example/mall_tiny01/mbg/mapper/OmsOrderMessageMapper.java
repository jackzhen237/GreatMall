package org.example.mall_tiny01.mbg.mapper;

import org.example.mall_tiny01.mbg.model.OmsOrderMessage;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

import java.util.Date;
import java.util.List;

/**
 * 本地消息表Mapper接口
 */
@Mapper
public interface OmsOrderMessageMapper {

    /**
     * 插入消息记录
     */
    int insert(OmsOrderMessage record);

    /**
     * 根据ID查询消息
     */
    OmsOrderMessage selectByPrimaryKey(Long id);

    /**
     * 根据订单ID查询消息
     */
    OmsOrderMessage selectByOrderId(Long orderId);

    /**
     * 查询待处理的消息（待发送或已发送但超时）
     */
    List<OmsOrderMessage> selectPendingMessages(@Param("statusList") List<Integer> statusList, 
                                                 @Param("currentTime") Date currentTime);

    /**
     * 更新消息状态
     */
    int updateStatus(@Param("id") Long id, @Param("status") Integer status);

    /**
     * 更新消息为已发送状态
     */
    int updateToSent(@Param("id") Long id);

    /**
     * 更新消息为已完成状态
     */
    int updateToCompleted(@Param("id") Long id);

    /**
     * 更新消息为失败状态
     */
    int updateToFailed(@Param("id") Long id, @Param("errorMessage") String errorMessage);

    /**
     * 更新消息内容
     */
    int updateMessageContent(@Param("id") Long id, @Param("messageContent") String messageContent);

    /**
     * 更新重试信息
     */
    int updateRetryInfo(@Param("id") Long id, @Param("retryCount") Integer retryCount,
                        @Param("nextRetryTime") Date nextRetryTime);

    /**
     * 删除已完成的消息（可选，用于清理历史数据）
     */
    int deleteCompletedBefore(Date date);
}