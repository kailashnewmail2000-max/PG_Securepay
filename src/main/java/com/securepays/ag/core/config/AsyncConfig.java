package com.securepays.ag.core.config;

import java.util.Map;
import java.util.concurrent.ThreadFactory;
import java.util.concurrent.ThreadPoolExecutor;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.slf4j.MDC;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.task.TaskExecutor;
import org.springframework.scheduling.annotation.AsyncConfigurer;
import org.springframework.scheduling.annotation.EnableAsync;
import org.springframework.scheduling.concurrent.ThreadPoolTaskExecutor;

@Configuration
@EnableAsync
public class AsyncConfig implements AsyncConfigurer {

    private static final Logger logger = LoggerFactory.getLogger(AsyncConfig.class);

    @Bean(name = "taskExecutor")
    public TaskExecutor taskExecutor() {
        ThreadFactory threadFactory = r -> {
            Thread thread = new Thread(r);
            thread.setName("Async-Thread-" + thread.getId());
            thread.setUncaughtExceptionHandler((t, e) -> {
                logger.error("Thread {} threw an exception", t.getName(), e);
            });
            return thread;
        };

        ThreadPoolTaskExecutor executor = new ThreadPoolTaskExecutor();
        executor.setCorePoolSize(100);
        executor.setMaxPoolSize(500);
        executor.setQueueCapacity(1000);
        executor.setThreadFactory(threadFactory);
        executor.setWaitForTasksToCompleteOnShutdown(true);
        executor.setAwaitTerminationSeconds(16
        		* 60);
        executor.setRejectedExecutionHandler(new ThreadPoolExecutor.CallerRunsPolicy());

        executor.setTaskDecorator(runnable -> {
            Map<String, String> contextMap = MDC.getCopyOfContextMap();
            return () -> {
                if (contextMap != null) {
                    MDC.setContextMap(contextMap);
                }
                MDC.put("threadName", Thread.currentThread().getName());
                MDC.put("threadId", String.valueOf(Thread.currentThread().getId()));

                try {
                    runnable.run();
                } finally {
                    MDC.clear(); // Always clean up
                }
            };
        });

        executor.initialize();
        return executor;
    }
}
