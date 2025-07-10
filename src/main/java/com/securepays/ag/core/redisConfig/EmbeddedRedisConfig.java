package com.securepays.ag.core.redisConfig;

import javax.annotation.PostConstruct;
import javax.annotation.PreDestroy;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.annotation.Configuration;

import redis.embedded.RedisServer;

@Configuration
public class EmbeddedRedisConfig {

	private static final Logger LOGGER = LoggerFactory.getLogger(EmbeddedRedisConfig.class);
	private RedisServer redisServer;

	@PostConstruct
	public void startRedis() {
		try {
			String redisServerPath = "src/main/resources/redis/redis-server";
			redisServer = new RedisServer(6379);
			redisServer.start();
			LOGGER.info("✅ Embedded Redis started on port 6379");
		} catch (Exception e) {
			e.printStackTrace();
			LOGGER.error("❌ Failed to start embedded Redis", e);
		}
	}

	@PreDestroy
	public void stopRedis() {
		if (redisServer != null && redisServer.isActive()) {
			redisServer.stop();
			LOGGER.info("🛑 Embedded Redis stopped");
		}
	}
}
