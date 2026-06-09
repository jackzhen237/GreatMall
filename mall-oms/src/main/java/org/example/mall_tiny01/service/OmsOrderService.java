package org.example.mall_tiny01.service;

import org.example.mall_tiny01.dto.*;
import org.example.mall_tiny01.dto.*;
import org.example.mall_tiny01.mbg.model.OmsOrder;

import java.util.List;
import java.util.Map;

public interface OmsOrderService {
    
    PageResult<OmsOrder> list(String orderSn, Integer status, Integer orderType,
                              Integer sourceType, String receiverKeyword, 
                              String createTime, Integer pageNum, Integer pageSize);
    
    int delete(List<Long> ids);
    
    int close(List<Long> ids, String note);
    
    int delivery(List<OmsOrderDeliveryParam> deliveryParams);
    
    int updateMoneyInfo(OmsOrderMoneyParam moneyParam);
    
    int updateReceiverInfo(OmsOrderReceiverInfoParam receiverInfoParam);
    
    int updateNote(Long id, String note, Integer status);
    
    OmsOrderDetail getDetail(Long id);

    /** 查询可抢订单列表 */
    List<OmsOrder> getGrabableOrders(int limit);

    /** 骑手抢单（原子操作，返回true=抢单成功） */
    boolean grabOrder(Long orderId, Long riderId);

    /** 查询骑手已分配的订单 */
    List<OmsOrder> getRiderOrders(Long riderId, Integer status);
}
