package org.example.mall_tiny01.config;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.SerializationFeature;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Primary;

/**
 * Jackson 配置 - 将 BigDecimal 序列化为数字而非字符串
 * 
 * 问题原因：Jackson 默认会将 BigDecimal 序列化为字符串（如 "22.59"），
 * 前端直接赋值给数字变量会导致显示为 0
 */
@Configuration
public class JacksonConfig {

    @Bean
    @Primary
    public ObjectMapper objectMapper() {
        ObjectMapper mapper = new ObjectMapper();
        
        // 将 BigDecimal 序列化为纯数字格式（如 22.59）而非字符串
        mapper.enable(SerializationFeature.WRITE_BIGDECIMAL_AS_PLAIN);
        
        return mapper;
    }
}
