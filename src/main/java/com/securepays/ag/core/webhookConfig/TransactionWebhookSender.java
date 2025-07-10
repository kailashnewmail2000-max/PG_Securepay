package com.securepays.ag.core.webhookConfig;

import java.math.BigDecimal;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.Optional;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;

import javax.annotation.PostConstruct;
import javax.annotation.PreDestroy;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.SerializationFeature;
import com.securepays.ag.core.TxnUtils.MongoDbUtils;
import com.securepays.ag.core.redisConfig.MerchantRedisCacheService;
import com.securepays.ag.pgcommons.persistence.entity.Transaction_Status;
import com.securepays.ag.pgcommons.persistence.entity.Transactions;

@Service
public class TransactionWebhookSender {

    @Autowired
    private MongoDbUtils mongoDbUtils;

    private static final Logger LOGGER = LoggerFactory.getLogger(TransactionWebhookSender.class);
    private static final int MAX_QUEUE_SIZE = 100_000;
    private static final int THREAD_POOL_SIZE = 200;

    private final MerchantRedisCacheService redisCacheService;
    private final BlockingQueue<WebhookTask> queue = new LinkedBlockingQueue<>(MAX_QUEUE_SIZE);
    private final ExecutorService executor = Executors.newFixedThreadPool(THREAD_POOL_SIZE);
    private final HttpClient client;
    private final ObjectMapper objectMapper = new ObjectMapper().disable(SerializationFeature.FAIL_ON_EMPTY_BEANS);

    private volatile boolean running = true;

    public TransactionWebhookSender(MerchantRedisCacheService redisCacheService) {
        this.redisCacheService = redisCacheService;
        this.client = HttpClient.newBuilder()
                .connectTimeout(Duration.ofSeconds(3))
                .executor(executor)
                .version(HttpClient.Version.HTTP_1_1)
                .build();
    }

    @PostConstruct
    public void initDispatcher() {
        var dispatcher = new Thread(() -> {
            while (running && !Thread.currentThread().isInterrupted()) {
                try {
                    var task = queue.take();
                    sendAsync(task);
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                    LOGGER.error("Webhook dispatcher interrupted", e);
                }
            }
        }, "Webhook-Dispatcher");
        dispatcher.setDaemon(true);
        dispatcher.start();
    }

    @PreDestroy
    public void shutdown() {
        running = false;
        executor.shutdown();
        try {
            if (!executor.awaitTermination(10, TimeUnit.SECONDS)) {
                executor.shutdownNow();
            }
        } catch (InterruptedException e) {
            executor.shutdownNow();
            Thread.currentThread().interrupt();
        }
    }

    public void sendWebhook(Transactions request, Transaction_Status txnStatus) throws Exception {
        if (request == null || txnStatus == null) {
            LOGGER.warn("Invalid webhook input: request or txnStatus is null");
            return;
        }

        var webhookUrl = Optional.ofNullable(redisCacheService.getWebhookUrl(request.getMe_id()));
        if (webhookUrl.isEmpty() || webhookUrl.get().isBlank()) {
            LOGGER.warn("Webhook URL not found for merchant: {}", request.getMe_id());
            return;
        }

        var response = new TransactionResponse("orderCompleted",
                new Payload(safe(request.getOrder_no()), safe(txnStatus.getPg_ref()), safe(request.getAg_ref()),
                        "COMPLETED", request.getAmount(),
                        new MetaInfo(safe(request.getUdf_1()), safe(request.getUdf_2()), safe(request.getUdf_3()),
                                safe(request.getUdf_4()), safe(request.getUdf_5())),
                        new PaymentDetail(paymode(request.getPaymode_id()), safe(txnStatus.getCust_ref()),
                                request.getAmount(), safe(txnStatus.getStatus()))));
        
        var jsonBody = objectMapper.writeValueAsString(response);

        mongoDbUtils.insertTransactionResponse(request, jsonBody, "WBR");

        if (!queue.offer(new WebhookTask(webhookUrl.get(), response, request))) {
            LOGGER.error("Webhook queue is full. Dropping event.");
        }
    }

    private void sendAsync(WebhookTask task) {
        try {
            var jsonBody = objectMapper.writeValueAsString(task.response());

            var request = HttpRequest.newBuilder()
                    .uri(URI.create(task.url()))
                    .timeout(Duration.ofSeconds(30))
                    .header("Content-Type", "application/json")
                    .POST(HttpRequest.BodyPublishers.ofString(jsonBody))
                    .build();

            client.sendAsync(request, HttpResponse.BodyHandlers.ofString())
                    .whenComplete((res, ex) -> {
                        if (ex != null) {
                            LOGGER.error("Webhook failed: {}", ex.getMessage());
                        } else {
                            LOGGER.info("Webhook sent. Status: {}, Body: {}", res.statusCode(), res.body());

                            try {
                                mongoDbUtils.insertTransactionResponse(task.transactions(), res.body(), "WBCB");
                            } catch (Exception e) {
                                LOGGER.error("Failed to insert transaction response: {}", e.getMessage());
                            }
                        }
                    });

        } catch (Exception e) {
            LOGGER.error("Failed to serialize or send webhook payload: {}", e.getMessage());
        }
    }

    private String safe(String value) {
        return (value == null || value.isBlank()) ? null : value;
    }

    private String paymode(String paymode) {
        return switch (Optional.ofNullable(paymode).orElse("").toUpperCase()) {
            case "CC" -> "Credit Card";
            case "DC" -> "Debit Card";
            case "UP" -> "UPI";
            case "NB" -> "Net Banking";
            case "WA" -> "Wallet";
            default -> "Unknown";
        };
    }

    // Webhook Task wrapper
    private record WebhookTask(String url, TransactionResponse response, Transactions transactions) {
    }

    // DTOs
    public record TransactionResponse(String event, Payload payload) {
    }

    public record Payload(String orderId, String bankRef, String transactionRef, String state, BigDecimal amount,
                          MetaInfo metaInfo, PaymentDetail paymentDetails) {
    }

    public record MetaInfo(String udf1, String udf2, String udf3, String udf4, String udf5) {
    }

    public record PaymentDetail(String paymentMode, String utrNumber, BigDecimal amount, String status) {
    }
}
