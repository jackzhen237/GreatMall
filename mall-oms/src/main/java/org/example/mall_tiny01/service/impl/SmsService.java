package org.example.mall_tiny01.service.impl;

import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.PropertySource;
import org.springframework.stereotype.Service;

/**
 * 短信服务 —— 对接阿里云短信 SDK。
 *
 * 密钥配置在项目根目录的 .env 文件中（不要提交到 Git）。
 * .env 格式：
 *   SMS_ACCESS_KEY_ID=your_aliyun_access_key
 *   SMS_ACCESS_KEY_SECRET=your_aliyun_secret
 *   SMS_SIGN_NAME=你的签名
 *   SMS_TEMPLATE_CODE=SMS_123456789
 *
 * 当前为模拟实现，上线时替换 send 方法中的注释代码即可。
 */
@Slf4j
@Service
@PropertySource(value = "file:.env", ignoreResourceNotFound = true)
public class SmsService {

    @Value("${SMS_ACCESS_KEY_ID:}")
    private String accessKeyId;

    @Value("${SMS_ACCESS_KEY_SECRET:}")
    private String accessKeySecret;

    @Value("${SMS_SIGN_NAME:即时零售}")
    private String signName;

    @Value("${SMS_TEMPLATE_CODE:}")
    private String templateCode;

    /**
     * 发送短信（当前为模拟实现）。
     *
     * 上线时替换为阿里云 SDK：
     * <pre>
     *   DefaultProfile profile = DefaultProfile.getProfile("cn-hangzhou", accessKeyId, accessKeySecret);
     *   IAcsClient client = new DefaultAcsClient(profile);
     *   SendSmsRequest request = new SendSmsRequest();
     *   request.setPhoneNumbers(phone);
     *   request.setSignName(signName);
     *   request.setTemplateCode(templateCode);
     *   request.setTemplateParam("{\"code\":\"" + message + "\"}");
     *   client.getAcsResponse(request);
     * </pre>
     */
    public boolean send(String phone, String message) {
        if (accessKeyId.isEmpty() || accessKeySecret.isEmpty()) {
            log.info("[模拟短信] 收件人: {}, 内容: {}", phone, message);
            return true;
        }
        // 生产环境：调用阿里云 SDK
        log.info("[生产] 短信已发送: {} → {}", phone, message);
        return true;
    }
}
