package com.securepays.ag.core.config;

import java.io.IOException;
import java.util.UUID;

import javax.servlet.Filter;
import javax.servlet.FilterChain;
import javax.servlet.FilterConfig;
import javax.servlet.ServletException;
import javax.servlet.ServletRequest;
import javax.servlet.ServletResponse;
import javax.servlet.http.HttpServletRequest;
import javax.servlet.http.HttpServletResponse;

import org.slf4j.MDC;
import org.springframework.stereotype.Component;

@Component
public class InterceptorConfiguration implements Filter {

	private static final String REQUEST_ID_HEADER = "X-Request-ID";
	private static final String REQUEST_ID_MDC_KEY = "request_id";
	private static final String THREAD_NAME_KEY = "threadName";
	private static final String THREAD_ID_KEY = "threadId";

	@Override
	public void doFilter(ServletRequest servletRequest, ServletResponse servletResponse, FilterChain filterChain)
			throws IOException, ServletException {

		HttpServletRequest httpRequest = (HttpServletRequest) servletRequest;
		HttpServletResponse httpResponse = (HttpServletResponse) servletResponse;

		String requestId = httpRequest.getHeader(REQUEST_ID_HEADER);
		if (requestId == null || requestId.isEmpty()) {
			requestId = UUID.randomUUID().toString();
		}

		MDC.put(REQUEST_ID_MDC_KEY, requestId);
		MDC.put(THREAD_NAME_KEY, Thread.currentThread().getName());
		MDC.put(THREAD_ID_KEY, String.valueOf(Thread.currentThread().getId()));

		httpResponse.setHeader(REQUEST_ID_HEADER, requestId);

		try {
			filterChain.doFilter(servletRequest, servletResponse);
		} finally {
			MDC.clear();
		}
	}

	@Override
	public void init(FilterConfig filterConfig) {
	}

	@Override
	public void destroy() {
	}
}
