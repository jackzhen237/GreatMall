package org.example.mall_tiny01.service.impl;

import com.alibaba.fastjson.JSON;
import lombok.extern.slf4j.Slf4j;
import org.example.mall_tiny01.mbg.model.UmsMemberReceiveAddress;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Service;

import java.util.*;
import java.util.concurrent.TimeUnit;
import java.util.stream.Collectors;

/**
 * 收货地址 Redis 服务 —— 全量替代 MySQL 地址表
 *
 * Redis:
 *   addr:info:{id}         Hash    name/phone/province/city/region/detail
 *   addr:member:{memberId} List    该会员的 addressId 列表
 *   addr:id:seq            String  自增 ID
 */
@Slf4j
@Service
public class AddressRedisService {

    @Autowired
    private StringRedisTemplate redis;

    @Autowired
    private RabbitTemplate rabbitTemplate;

    private static final String INFO_KEY = "addr:info:";
    private static final String MEMBER_KEY = "addr:member:";
    private static final String SEQ_KEY = "addr:id:seq";
    private static final int TTL_DAYS = 30;

    /** 新增地址 → 返回 addressId */
    public Long add(UmsMemberReceiveAddress addr) {
        Long id = redis.opsForValue().increment(SEQ_KEY);

        Map<String, String> map = new HashMap<>();
        map.put("memberId", String.valueOf(addr.getMemberId()));
        map.put("name", nvl(addr.getName()));
        map.put("phone", nvl(addr.getPhoneNumber()));
        map.put("province", nvl(addr.getProvince()));
        map.put("city", nvl(addr.getCity()));
        map.put("region", nvl(addr.getRegion()));
        map.put("detail", nvl(addr.getDetailAddress()));
        map.put("defaultStatus", String.valueOf(addr.getDefaultStatus() == null ? 0 : addr.getDefaultStatus()));

        redis.opsForHash().putAll(INFO_KEY + id, map);
        redis.expire(INFO_KEY + id, TTL_DAYS, TimeUnit.DAYS);
        redis.opsForList().rightPush(MEMBER_KEY + addr.getMemberId(), String.valueOf(id));

        // 发送 MQ 给 Agent 做地址编码
        Map<String, Object> msg = new HashMap<>();
        msg.put("addressId", id);
        msg.put("text", addr.getProvince() + addr.getCity() + addr.getRegion() + addr.getDetailAddress());
        rabbitTemplate.convertAndSend("order.exchange", "addr.geocode", JSON.toJSONString(msg));

        log.info("地址已保存 Redis - id: {}, memberId: {}", id, addr.getMemberId());
        return id;
    }

    /** 删除 */
    public void delete(Long id) {
        redis.delete(INFO_KEY + id);
    }

    /** 会员地址列表 */
    public List<UmsMemberReceiveAddress> list(Long memberId) {
        List<String> ids = redis.opsForList().range(MEMBER_KEY + memberId, 0, -1);
        if (ids == null || ids.isEmpty()) return Collections.emptyList();
        return ids.stream()
                .map(Long::parseLong)
                .map(this::getDetail)
                .filter(Objects::nonNull)
                .collect(Collectors.toList());
    }

    /** 地址详情 */
    public UmsMemberReceiveAddress getDetail(Long id) {
        Map<Object, Object> map = redis.opsForHash().entries(INFO_KEY + id);
        if (map == null || map.isEmpty()) return null;

        UmsMemberReceiveAddress addr = new UmsMemberReceiveAddress();
        addr.setId(id);
        addr.setMemberId(toLong(map.get("memberId")));
        addr.setName(str(map.get("name")));
        addr.setPhoneNumber(str(map.get("phone")));
        addr.setProvince(str(map.get("province")));
        addr.setCity(str(map.get("city")));
        addr.setRegion(str(map.get("region")));
        addr.setDetailAddress(str(map.get("detail")));
        addr.setDefaultStatus(toInt(map.get("defaultStatus")));
        return addr;
    }

    private static String nvl(String s) { return s == null ? "" : s; }
    private static String str(Object o) { return o == null ? "" : o.toString(); }
    private static Long toLong(Object o) { try { return Long.parseLong(o.toString()); } catch (Exception e) { return null; } }
    private static Integer toInt(Object o) { try { return Integer.parseInt(o.toString()); } catch (Exception e) { return 0; } }
}
