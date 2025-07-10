package com.securepays.ag.core.config;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.cors.CorsConfiguration;
import org.springframework.web.cors.reactive.CorsWebFilter;
import org.springframework.web.cors.reactive.UrlBasedCorsConfigurationSource;

import java.util.List;

/**
 * @author Avinash Kushwaha
 */
@Configuration
public class WebCorsConfig {

	@Bean
	public CorsWebFilter corsWebFilter() {
		var corsConfig = new CorsConfiguration();

		corsConfig.setAllowedOriginPatterns(List.of("*"));

		corsConfig.setAllowedMethods(List.of("GET", "POST"));

		corsConfig.setAllowedHeaders(List.of("*"));

		corsConfig.setAllowCredentials(true);

		var source = new UrlBasedCorsConfigurationSource();
		source.registerCorsConfiguration("/**", corsConfig);

		return new CorsWebFilter(source);
	}
}
