package org.example.mallai.tools;

import dev.langchain4j.agent.tool.Tool;
import org.example.mall_tiny01.dto.FulfillmentParam;
import org.example.mall_tiny01.dto.Result;
import org.example.mall_tiny01.dto.RiderInfo;
import org.example.mall_tiny01.feign.OmsFeignClient;
import org.example.mall_tiny01.feign.PmsFeignClient;
import org.example.mall_tiny01.feign.UmsFeignClient;
import org.example.mall_tiny01.mbg.model.OmsOrder;
import org.example.mall_tiny01.mbg.model.PmsBrand;
import org.example.mall_tiny01.mbg.model.PmsProduct;
import org.example.mall_tiny01.dto.PmsPortalProductDetail;
import org.example.mallai.config.MCPConfig;
import org.springframework.stereotype.Component;

import java.util.List;

/**
 * MCP 工具集成类
 * 
 * 功能说明：
 * - 封装 MCP 协议的工具调用
 * - 提供 Agent 与 MCP 服务器交互的桥接
 * 
 * 使用方式：
 * - Agent 通过 @Tool 注解的方法调用 MCP 工具
 * - 工具执行结果会返回给 Agent 继续处理
 */
@Component
public class MCPTools {

    private final MCPConfig mcpConfig;
    private final PmsFeignClient pmsFeignClient;
    private final UmsFeignClient umsFeignClient;
    private final OmsFeignClient omsFeignClient;

    public MCPTools(MCPConfig mcpConfig, PmsFeignClient pmsFeignClient, 
                    UmsFeignClient umsFeignClient, OmsFeignClient omsFeignClient) {
        this.mcpConfig = mcpConfig;
        this.pmsFeignClient = pmsFeignClient;
        this.umsFeignClient = umsFeignClient;
        this.omsFeignClient = omsFeignClient;
    }

    /**
     * 调用 MCP 工具：读取文件
     * 
     * @param filePath 文件路径
     * @return 文件内容
     */
    @Tool("读取文件内容")
    public String readFile(String filePath) {
        // 这里实现读取文件的逻辑，可以通过 MCP 协议调用外部文件系统工具
        if (!mcpConfig.isMcpEnabled()) {
            return "MCP 功能未启用";
        }
        return "从 MCP 文件系统读取文件：" + filePath;
    }

    /**
     * 调用 MCP 工具：写入文件
     * 
     * @param filePath 文件路径
     * @param content 文件内容
     * @return 操作结果
     */
    @Tool("写入文件内容")
    public String writeFile(String filePath, String content) {
        if (!mcpConfig.isMcpEnabled()) {
            return "MCP 功能未启用";
        }
        return "通过 MCP 文件系统写入文件：" + filePath;
    }

    /**
     * 调用 MCP 工具：执行命令
     * 
     * @param command 要执行的命令
     * @return 命令执行结果
     */
    @Tool("执行系统命令")
    public String executeCommand(String command) {
        if (!mcpConfig.isMcpEnabled()) {
            return "MCP 功能未启用";
        }
        return "通过 MCP 执行命令：" + command;
    }

    /**
     * 通过 Feign 远程调用：查询商品详情
     * 
     * 调用链路：
     * mall-ai → mall-api (PmsFeignClient) → mall-pms → CacheQueryService 多级缓存
     * 
     * @param productId 商品ID
     * @return 商品详情信息
     */
    @Tool("查询商品详情")
    public String queryProductDetail(Long productId) {
        if (!mcpConfig.isMcpEnabled()) {
            return "MCP 功能未启用";
        }
        Result<PmsPortalProductDetail> result = pmsFeignClient.getProductDetail(productId);
        if (result != null && result.getCode() != null && result.getCode() == 200) {
            PmsPortalProductDetail product = result.getData();
            return String.format("商品ID:%d, 商品名称:%s, 价格:%s",
                product.getProduct().getId(),
                product.getProduct().getName(),
                product.getProduct().getPrice());
        }
        return "查询失败:" + (result != null ? result.getMessage() : "未知错误");
    }

    /**
     * 通过 Feign 远程调用：查询商品基本信息
     * 
     * @param productId 商品ID
     * @return 商品信息
     */
    @Tool("查询商品信息")
    public String queryProduct(Long productId) {
        if (!mcpConfig.isMcpEnabled()) {
            return "MCP 功能未启用";
        }
        Result<PmsProduct> result = pmsFeignClient.getProduct(productId);
        if (result != null && result.getCode() != null && result.getCode() == 200) {
            PmsProduct product = result.getData();
            return String.format("商品ID:%d, 商品名称:%s", product.getId(), product.getName());
        }
        return "查询失败:" + (result != null ? result.getMessage() : "未知错误");
    }

    /**
     * 通过 Feign 远程调用：查询品牌详情
     * 
     * @param brandId 品牌ID
     * @return 品牌信息
     */
    @Tool("查询品牌详情")
    public String queryBrandDetail(Long brandId) {
        if (!mcpConfig.isMcpEnabled()) {
            return "MCP 功能未启用";
        }
        Result<PmsBrand> result = pmsFeignClient.getBrandDetail(brandId);
        if (result != null && result.getCode() != null && result.getCode() == 200) {
            PmsBrand brand = result.getData();
            return String.format("品牌ID:%d, 品牌名称:%s", brand.getId(), brand.getName());
        }
        return "查询失败:" + (result != null ? result.getMessage() : "未知错误");
    }

    /**
     * 通过 Feign 远程调用：查询购物车商品信息
     * 
     * @param productId 商品ID
     * @return 购物车商品信息
     */
    @Tool("查询购物车商品")
    public String queryCartProduct(Long productId) {
        if (!mcpConfig.isMcpEnabled()) {
            return "MCP 功能未启用";
        }
        return "购物车商品查询 - 商品ID:" + productId;
    }
    
    /**
     * 调用 MCP 工具：浏览网页
     * 
     * @param url 网页地址
     * @return 网页内容
     */
    @Tool("浏览网页")
    public String browseWeb(String url) {
        if (!mcpConfig.isMcpEnabled()) {
            return "MCP 功能未启用";
        }
        return "通过 MCP 浏览网页：" + url;
    }

    // ==================== 即时零售履约相关工具 ====================

    /**
     * 查询订单状态（履约场景）
     * 
     * @param orderId 订单ID
     * @return 订单状态、骑手信息、预计送达时间等
     */
    @Tool("查询订单状态和履约信息")
    public String queryOrderStatus(Long orderId) {
        Result<OmsOrder> result = omsFeignClient.getOrderDetail(orderId);
        if (result != null && result.getCode() == 200 && result.getData() != null) {
            OmsOrder order = result.getData();
            return String.format("订单ID:%d, 状态:%d, 骑手:%s(%s), 预计送达:%s, 配送距离:%.2fkm",
                order.getId(),
                order.getStatus(),
                order.getRiderName() != null ? order.getRiderName() : "未分配",
                order.getRiderPhone() != null ? order.getRiderPhone() : "-",
                order.getEstimatedDeliveryTime() != null ? order.getEstimatedDeliveryTime().toString() : "未设置",
                order.getDeliveryDistance() != null ? order.getDeliveryDistance() : 0
            );
        }
        return "查询失败:" + (result != null ? result.getMessage() : "未知错误");
    }

    /**
     * 修改预计送达时间（ETA）
     * 
     * @param orderId 订单ID
     * @param delayMinutes 延迟分钟数
     * @return 操作结果
     */
    @Tool("修改订单预计送达时间")
    public String updateETA(Long orderId, int delayMinutes) {
        FulfillmentParam param = new FulfillmentParam();
        param.setOrderId(orderId);
        param.setEstimatedMinutes(delayMinutes);
        param.setExceptionReason("骑手上报延迟");
        
        Result<String> result = omsFeignClient.updateEstimatedDeliveryTime(param);
        return result != null && result.getCode() == 200 
            ? "ETA 修改成功，新预计送达时间已通知用户" 
            : "修改失败:" + (result != null ? result.getMessage() : "未知错误");
    }

    /**
     * 查询空闲骑手
     * 
     * @param userLatitude 用户纬度
     * @param userLongitude 用户经度
     * @return 附近空闲骑手列表
     */
    @Tool("查询附近空闲骑手")
    public String queryIdleRiders(double userLatitude, double userLongitude) {
        Result<List<RiderInfo>> result = omsFeignClient.queryIdleRiders(
            userLatitude, userLongitude, 5.0
        );
        
        if (result != null && result.getCode() == 200 && result.getData() != null) {
            List<RiderInfo> riders = result.getData();
            if (riders.isEmpty()) {
                return "附近 5km 内暂无空闲骑手";
            }
            
            StringBuilder sb = new StringBuilder();
            sb.append("找到 ").append(riders.size()).append(" 名空闲骑手:\n");
            for (RiderInfo rider : riders) {
                sb.append(String.format("- 骑手:%s, 距离:%.2fkm, 评分:%.1f, 今日完成:%d单\n",
                    rider.getRiderName(),
                    rider.getDistanceToUser() != null ? rider.getDistanceToUser() : 0,
                    rider.getRating() != null ? rider.getRating() : 0,
                    rider.getTodayCompletedOrders() != null ? rider.getTodayCompletedOrders() : 0
                ));
            }
            return sb.toString();
        }
        return "查询失败:" + (result != null ? result.getMessage() : "未知错误");
    }

    /**
     * 发送安抚短信
     * 
     * @param orderId 订单ID
     * @param message 短信内容
     * @return 操作结果
     */
    @Tool("发送安抚短信给用户")
    public String sendSms(Long orderId, String message) {
        // TODO: 调用短信服务发送安抚短信
        System.out.println("[模拟] 发送安抚短信 - orderId: " + orderId + ", message: " + message);
        return "短信发送成功，用户已收到通知";
    }

    /**
     * 获取当前天气（模拟数据——实际对接高德/和风天气 API）。
     * 用于 Agent 根据天气动态调整派单权重参数。
     *
     * @return JSON 格式天气信息
     */
    @Tool("获取当前天气信息（根据天气调整派单策略）")
    public String getCurrentWeather() {
        // 模拟天气数据（实际应调用天气 API）
        String[] conditions = {"晴天", "多云", "小雨", "大雨", "暴雨", "大风", "高温"};
        String weather = conditions[new java.util.Random().nextInt(conditions.length)];
        double temperature = 15 + new java.util.Random().nextDouble() * 20; // 15-35°C

        return String.format(
                "{\"weather\":\"%s\", \"temperature\":%.1f, \"affects_dispatch\":%s}",
                weather, temperature,
                weather.contains("雨") || weather.contains("风") || weather.contains("高温"));
    }

    /**
     * Agent 根据上下文动态调整智能派单权重参数。
     * 供后续 MallAgentImpl 调用，实现权重动态化。
     *
     * @param weather    天气情况
     * @param loadRate   系统当前负载率（0-1）
     * @return 调整后的权重参数
     */
    @Tool("根据天气和系统负载动态调整派单权重")
    public String adjustDispatchWeights(String weather, double loadRate) {
        double distanceWeight = 0.4;
        double loadWeight = 0.3;
        double ratingWeight = 0.2;
        double expWeight = 0.1;

        // 恶劣天气：降距离权重，加安全/经验权重
        if (weather.contains("雨") || weather.contains("风")) {
            distanceWeight = 0.25;
            loadWeight = 0.25;
            ratingWeight = 0.2;
            expWeight = 0.3;  // 经验丰富骑手更优先
        }

        // 高负载：降距离权重，加负载权重（优先清空已有订单多的骑手）
        if (loadRate > 0.8) {
            distanceWeight = 0.25;
            loadWeight = 0.40;
            ratingWeight = 0.2;
            expWeight = 0.15;
        }

        return String.format(
                "{\"distanceWeight\":%.2f, \"loadWeight\":%.2f, \"ratingWeight\":%.2f, \"expWeight\":%.2f}",
                distanceWeight, loadWeight, ratingWeight, expWeight);
    }
}