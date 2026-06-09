package org.example.mall_tiny01.config;

import org.springframework.amqp.core.*;
import org.springframework.amqp.rabbit.config.SimpleRabbitListenerContainerFactory;
import org.springframework.amqp.rabbit.connection.ConnectionFactory;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.amqp.support.converter.Jackson2JsonMessageConverter;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * RabbitMQ 配置类
 * 
 * 队列设计：
 * 1. order.create.queue - 订单创建消息队列
 * 2. order.create.dlx.queue - 订单创建死信队列（处理失败消息）
 * 3. order.notify.queue - 订单通知消息队列
 */
@Configuration
public class RabbitMQConfig {

    /**
     * 订单创建交换机
     */
    public static final String ORDER_EXCHANGE = "order.exchange";

    /**
     * 订单创建队列
     */
    public static final String ORDER_CREATE_QUEUE = "order.create.queue";

    /**
     * 订单创建路由键
     */
    public static final String ORDER_CREATE_ROUTING_KEY = "order.create";

    /**
     * 订单创建死信队列
     */
    public static final String ORDER_CREATE_DLX_QUEUE = "order.create.dlx.queue";

    /**
     * 订单通知队列
     */
    public static final String ORDER_NOTIFY_QUEUE = "order.notify.queue";

    /**
     * 订单通知路由键
     */
    public static final String ORDER_NOTIFY_ROUTING_KEY = "order.notify";

    /**
     * 订单超时延迟队列（消息带 TTL，过期转入死信）
     */
    public static final String ORDER_TIMEOUT_DELAY_QUEUE = "order.timeout.delay.queue";

    /**
     * 订单超时死信队列（延迟队列的消息过期后到达这里，消费者处理取消逻辑）
     */
    public static final String ORDER_TIMEOUT_QUEUE = "order.timeout.queue";

    /**
     * 配送完成队列
     */
    public static final String DELIVERY_COMPLETED_QUEUE = "delivery.completed.queue";

    /**
     * 配送完成路由键
     */
    public static final String DELIVERY_COMPLETED_ROUTING_KEY = "delivery.completed";

    /**
     * 骑手派单通知队列
     */
    public static final String RIDER_DISPATCH_QUEUE = "rider.dispatch.queue";

    /**
     * 骑手派单通知路由键
     */
    public static final String RIDER_DISPATCH_ROUTING_KEY = "rider.dispatch";

    /**
     * 地址编码队列（Agent 消费）
     */
    public static final String ADDR_GEOCODE_QUEUE = "addr.geocode.queue";

    /**
     * 地址编码路由键
     */
    public static final String ADDR_GEOCODE_ROUTING_KEY = "addr.geocode";

    /**
     * 订单超时路由键
     */
    public static final String ORDER_TIMEOUT_ROUTING_KEY = "order.timeout";

    @Value("${spring.rabbitmq.listener.simple.prefetch:10}")
    private int prefetchCount;

    /**
     * 订单交换机（主题交换机）
     */
    @Bean
    public Exchange orderExchange() {
        return ExchangeBuilder.topicExchange(ORDER_EXCHANGE)
                .durable(true)  // 持久化
                .build();
    }

    /**
     * 订单创建队列
     */
    @Bean
    public Queue orderCreateQueue() {
        return QueueBuilder.durable(ORDER_CREATE_QUEUE)
                // 死信交换机
                .deadLetterExchange(ORDER_EXCHANGE)
                // 死信路由键
                .deadLetterRoutingKey(ORDER_CREATE_DLX_QUEUE)
                // 消息过期时间 10分钟
                .ttl(600000)
                .build();
    }

    /**
     * 订单创建死信队列
     */
    @Bean
    public Queue orderCreateDlxQueue() {
        return QueueBuilder.durable(ORDER_CREATE_DLX_QUEUE)
                .build();
    }

    /**
     * 订单通知队列
     */
    @Bean
    public Queue orderNotifyQueue() {
        return QueueBuilder.durable(ORDER_NOTIFY_QUEUE)
                .build();
    }

    /**
     * 订单创建队列绑定
     */
    @Bean
    public Binding orderCreateBinding() {
        return BindingBuilder.bind(orderCreateQueue())
                .to(orderExchange())
                .with(ORDER_CREATE_ROUTING_KEY)
                .noargs();
    }

    /**
     * 订单创建死信队列绑定
     */
    @Bean
    public Binding orderCreateDlxBinding() {
        return BindingBuilder.bind(orderCreateDlxQueue())
                .to(orderExchange())
                .with(ORDER_CREATE_DLX_QUEUE)
                .noargs();
    }

    /**
     * 订单通知队列绑定
     */
    @Bean
    public Binding orderNotifyBinding() {
        return BindingBuilder.bind(orderNotifyQueue())
                .to(orderExchange())
                .with(ORDER_NOTIFY_ROUTING_KEY)
                .noargs();
    }

    // ==================== 地址编码队列（Agent 消费） ====================

    @Bean
    public Queue addrGeocodeQueue() {
        return QueueBuilder.durable(ADDR_GEOCODE_QUEUE).build();
    }

    @Bean
    public Binding addrGeocodeBinding() {
        return BindingBuilder.bind(addrGeocodeQueue())
                .to(orderExchange())
                .with(ADDR_GEOCODE_ROUTING_KEY)
                .noargs();
    }

    // ==================== 配送完成事件队列 ====================

    @Bean
    public Queue deliveryCompletedQueue() {
        return QueueBuilder.durable(DELIVERY_COMPLETED_QUEUE)
                .deadLetterExchange(ORDER_EXCHANGE)
                .deadLetterRoutingKey(ORDER_CREATE_DLX_QUEUE)
                .ttl(600000)
                .build();
    }

    @Bean
    public Binding deliveryCompletedBinding() {
        return BindingBuilder.bind(deliveryCompletedQueue())
                .to(orderExchange())
                .with(DELIVERY_COMPLETED_ROUTING_KEY)
                .noargs();
    }

    // ==================== 骑手派单通知队列 ====================

    @Bean
    public Queue riderDispatchQueue() {
        return QueueBuilder.durable(RIDER_DISPATCH_QUEUE)
                .deadLetterExchange(ORDER_EXCHANGE)
                .deadLetterRoutingKey(ORDER_CREATE_DLX_QUEUE)
                .ttl(600000) // 10分钟未消费进DLX
                .build();
    }

    @Bean
    public Binding riderDispatchBinding() {
        return BindingBuilder.bind(riderDispatchQueue())
                .to(orderExchange())
                .with(RIDER_DISPATCH_ROUTING_KEY)
                .noargs();
    }

    // ==================== 订单超时取消（延迟队列） ====================

    /**
     * 订单超时延迟队列 —— 消息带 TTL 20 分钟，过期后自动转入 ORDER_TIMEOUT_QUEUE
     */
    @Bean
    public Queue orderTimeoutDelayQueue() {
        return QueueBuilder.durable(ORDER_TIMEOUT_DELAY_QUEUE)
                .deadLetterExchange(ORDER_EXCHANGE)
                .deadLetterRoutingKey(ORDER_TIMEOUT_QUEUE)
                .ttl(1_200_000)  // 120 万毫秒 = 20 分钟
                .build();
    }

    /**
     * 订单超时处理队列 —— 延迟队列的消息过期后到达这里
     */
    @Bean
    public Queue orderTimeoutQueue() {
        return QueueBuilder.durable(ORDER_TIMEOUT_QUEUE).build();
    }

    /**
     * 延迟队列绑定
     */
    @Bean
    public Binding orderTimeoutDelayBinding() {
        return BindingBuilder.bind(orderTimeoutDelayQueue())
                .to(orderExchange())
                .with(ORDER_TIMEOUT_ROUTING_KEY)
                .noargs();
    }

    /**
     * 超时死信队列绑定
     */
    @Bean
    public Binding orderTimeoutBinding() {
        return BindingBuilder.bind(orderTimeoutQueue())
                .to(orderExchange())
                .with(ORDER_TIMEOUT_QUEUE)
                .noargs();
    }

    /**
     * JSON 消息转换器
     */
    @Bean
    public Jackson2JsonMessageConverter jackson2JsonMessageConverter() {
        return new Jackson2JsonMessageConverter();
    }

    /**
     * RabbitTemplate 配置
     */
    @Bean
    public RabbitTemplate rabbitTemplate(ConnectionFactory connectionFactory) {
        RabbitTemplate rabbitTemplate = new RabbitTemplate(connectionFactory);
        rabbitTemplate.setMessageConverter(jackson2JsonMessageConverter());
        // 开启消息确认
        rabbitTemplate.setConfirmCallback((correlationData, ack, cause) -> {
            if (ack) {
                // log.info("消息发送成功, correlationData: {}", correlationData);
            } else {
                // log.error("消息发送失败, correlationData: {}, cause: {}", correlationData, cause);
            }
        });
        return rabbitTemplate;
    }

    /**
     * 消费者监听容器工厂（Jackson 转换器，用于处理 JSON 消息）
     */
    @Bean
    public SimpleRabbitListenerContainerFactory rabbitListenerContainerFactory(ConnectionFactory connectionFactory) {
        SimpleRabbitListenerContainerFactory factory = new SimpleRabbitListenerContainerFactory();
        factory.setConnectionFactory(connectionFactory);
        factory.setMessageConverter(jackson2JsonMessageConverter());
        factory.setPrefetchCount(prefetchCount);
        factory.setAcknowledgeMode(AcknowledgeMode.AUTO);
        return factory;
    }

    /**
     * 文本消费者工厂（String 转换器，用于 addr.geocode 等纯文本队列）
     */
    @Bean
    public SimpleRabbitListenerContainerFactory textListenerContainerFactory(ConnectionFactory connectionFactory) {
        SimpleRabbitListenerContainerFactory factory = new SimpleRabbitListenerContainerFactory();
        factory.setConnectionFactory(connectionFactory);
        factory.setPrefetchCount(1);
        factory.setAcknowledgeMode(AcknowledgeMode.AUTO);
        return factory;
    }
}