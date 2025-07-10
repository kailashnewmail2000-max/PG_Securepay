package com.securepays.ag.core.redisConfig;

import java.time.Duration;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.data.redis.core.RedisTemplate;
import org.springframework.stereotype.Service;

import com.securepays.ag.core.TxnUtils.MongoDbUtils;
import com.securepays.ag.pgcommons.persistence.entity.Merchant_Tech_Config;

@Service
public class MerchantRedisCacheService {

    private static final Logger logger = LoggerFactory.getLogger(MerchantRedisCacheService.class);

    private final RedisTemplate<String, String> redisTemplate;
    private final MongoDbUtils mongoDbUtils;

    public MerchantRedisCacheService(RedisTemplate<String, String> redisTemplate, MongoDbUtils mongoDbUtils) {
        this.redisTemplate = redisTemplate;
        this.mongoDbUtils = mongoDbUtils;
    }

    public String getWebhookUrl(String merchantId) {
        String key = "merchant:url:" + merchantId;
        try {
            String url = redisTemplate.opsForValue().get(key);
            if (url != null && !url.isBlank()) {
                return url;
            }

            Merchant_Tech_Config techConfig = mongoDbUtils.findWebhookUrlByMerchantId(merchantId);
            if (techConfig != null && techConfig.getCallBackUrl() != null) {
                String callbackUrl = techConfig.getCallBackUrl();
                redisTemplate.opsForValue().set(key, callbackUrl, Duration.ofMinutes(10));
                return callbackUrl;
            }

            logger.warn("Callback URL not found for merchantId: {}", merchantId);
        } catch (Exception e) {
            logger.error("Error fetching webhook URL for merchantId: {}", merchantId, e);
        }

        return null;
    }

    public void invalidate(String merchantId) {
        String key = "merchant:url:" + merchantId;
        try {
            Boolean deleted = redisTemplate.delete(key);
            if (Boolean.TRUE.equals(deleted)) {
                logger.info("Cache invalidated for merchantId: {}", merchantId);
            } else {
                logger.warn("No cache found to invalidate for merchantId: {}", merchantId);
            }
        } catch (Exception e) {
            logger.error("Error invalidating cache for merchantId: {}", merchantId, e);
        }
    }
}
