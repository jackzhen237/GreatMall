package org.example.mall_tiny01.service.impl;

import com.alibaba.fastjson.JSON;
import org.example.mall_tiny01.config.CacheQueryService;
import org.example.mall_tiny01.dto.CartProduct;
import org.example.mall_tiny01.dto.CartPromotionItem;
import org.example.mall_tiny01.feign.PmsFeignClient;
import org.example.mall_tiny01.feign.UmsFeignClient;
import org.example.mall_tiny01.mbg.mapper.OmsCartItemMapper;
import org.example.mall_tiny01.mbg.model.OmsCartItem;
import org.example.mall_tiny01.mbg.model.UmsMember;
import org.example.mall_tiny01.service.CartItemService;
import org.springframework.beans.BeanUtils;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.Date;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;

@Service
public class CartItemServiceimpl implements CartItemService {

    @Autowired
    private OmsCartItemMapper omsCartItemMapper;

    @Autowired
    private PmsFeignClient pmsFeignClient;

    @Autowired
    private UmsFeignClient umsFeignClient;

    @Autowired
    private CacheQueryService cacheService;

    private static String cacheKey(Long memberId) {
        return "cart:member:" + memberId;
    }

    @Override
    public void add(OmsCartItem cartItem) {
        if (cartItem.getCreateDate() == null) {
            cartItem.setCreateDate(new Date());
        }
        if (cartItem.getModifyDate() == null) {
            cartItem.setModifyDate(new Date());
        }
        if (cartItem.getDeleteStatus() == null) {
            cartItem.setDeleteStatus(0);
        }
        // 前端可能不传 productSkuId，从产品详情获取第一个 SKU ID（单次 Feign 调用，不会超时）
        if (cartItem.getProductSkuId() == null && cartItem.getProductId() != null) {
            try {
                var detailResult = pmsFeignClient.getProductDetail(cartItem.getProductId());
                if (detailResult != null && detailResult.getData() != null) {
                    var skuList = detailResult.getData().getSkuStockList();
                    if (skuList != null && !skuList.isEmpty()) {
                        cartItem.setProductSkuId(skuList.get(0).getId());
                    }
                }
            } catch (Exception ignored) {
            }
        }
        omsCartItemMapper.insertSelective(cartItem);
        cacheService.invalidate(cacheKey(cartItem.getMemberId()));
    }

    @Override
    public void clear(Long memberId) {
        omsCartItemMapper.deleteByMemberId(memberId);
        cacheService.invalidate(cacheKey(memberId));
    }

    @Override
    public void delete(List<Long> ids) {
        if (ids == null || ids.isEmpty()) return;
        OmsCartItem item = omsCartItemMapper.selectByPrimaryKey(ids.get(0));
        omsCartItemMapper.deleteBatch(ids);
        if (item != null) {
            cacheService.invalidate(cacheKey(item.getMemberId()));
        }
    }

    @Override
    public CartProduct getProduct(Long productId) {
        return pmsFeignClient.getCartProduct(productId).getData();
    }

    @Override
    public List<OmsCartItem> list(Long memberId) {
        String key = cacheKey(memberId);
        String json = cacheService.query(key, String.class, () -> {
            List<OmsCartItem> items = omsCartItemMapper.listByMemberId(memberId);
            return JSON.toJSONString(items);
        });
        if (json == null || json.isEmpty()) {
            return new ArrayList<>();
        }
        return JSON.parseArray(json, OmsCartItem.class);
    }

    @Override
    public List<CartPromotionItem> listPromotion(Long memberId, List<Long> cartIds) {
        List<OmsCartItem> allItems = list(memberId);
        List<OmsCartItem> filtered;
        if (cartIds != null && !cartIds.isEmpty()) {
            Set<Long> idSet = new HashSet<>(cartIds);
            filtered = allItems.stream().filter(i -> idSet.contains(i.getId())).collect(Collectors.toList());
        } else {
            filtered = allItems;
        }
        return filtered.stream().map(item -> {
            CartPromotionItem promo = new CartPromotionItem();
            // 手动复制属性，避免 BeanUtils.copyProperties 无法正确复制
            promo.setId(item.getId());
            promo.setProductId(item.getProductId());
            promo.setProductSkuId(item.getProductSkuId());
            promo.setProductName(item.getProductName());
            promo.setProductPic(item.getProductPic());
            promo.setQuantity(item.getQuantity());
            promo.setPrice(item.getPrice());
            promo.setMemberId(item.getMemberId());
            promo.setProductCategoryId(item.getProductCategoryId());
            promo.setProductBrand(item.getProductBrand());
            promo.setProductSn(item.getProductSn());
            promo.setProductAttr(item.getProductAttr());
            promo.setCreateDate(item.getCreateDate());
            promo.setModifyDate(item.getModifyDate());
            promo.setDeleteStatus(item.getDeleteStatus());
            return promo;
        }).collect(Collectors.toList());
    }

    @Override
    public void updateAttr(OmsCartItem cartItem) {
        if (cartItem.getModifyDate() == null) {
            cartItem.setModifyDate(new Date());
        }
        omsCartItemMapper.updateByPrimaryKeySelective(cartItem);
        OmsCartItem existing = omsCartItemMapper.selectByPrimaryKey(cartItem.getId());
        if (existing != null) {
            cacheService.invalidate(cacheKey(existing.getMemberId()));
        }
    }

    @Override
    public void updateQuantity(Long id, Integer quantity) {
        OmsCartItem existing = omsCartItemMapper.selectByPrimaryKey(id);
        OmsCartItem cartItem = new OmsCartItem();
        cartItem.setId(id);
        cartItem.setQuantity(quantity);
        cartItem.setModifyDate(new Date());
        omsCartItemMapper.updateByPrimaryKeySelective(cartItem);
        if (existing != null) {
            cacheService.invalidate(cacheKey(existing.getMemberId()));
        }
    }

    @Override
    public List<CartPromotionItem> listPromotionByUsername(String username, List<Long> cartIds) {
        UmsMember member = umsFeignClient.getMemberByUsername(username).getData();
        if (member == null) {
            throw new RuntimeException("用户不存在");
        }
        return listPromotion(member.getId(), cartIds);
    }
}
