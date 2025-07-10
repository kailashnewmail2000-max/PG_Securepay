package com.securepays.ag.core.config;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.security.SecureRandom;
import java.security.cert.X509Certificate;
import java.time.Duration;
import java.util.*;
import java.util.concurrent.*;
import java.util.logging.Level;
import java.util.logging.Logger;
import javax.net.ssl.SSLContext;
import javax.net.ssl.TrustManager;
import javax.net.ssl.X509TrustManager;
import org.springframework.http.HttpMethod;
import org.springframework.stereotype.Component;

/**
 * High-throughput HTTP client for internal use. Supports both HTTP/HTTPS, and
 * asynchronous execution. Includes relaxed SSL for non-production use.
 */
@Component
public class HighThroughputHttpClient {

	private static final Logger LOGGER = Logger.getLogger(HighThroughputHttpClient.class.getName());

	private static final SSLContext INSECURE_SSL_CONTEXT = createInsecureSSLContext();

	private static final HttpClient CLIENT = HttpClient.newBuilder().sslContext(INSECURE_SSL_CONTEXT)
			.connectTimeout(Duration.ofSeconds(30)).followRedirects(HttpClient.Redirect.NORMAL)
			.version(HttpClient.Version.HTTP_2).build();

	public record Response(int statusCode, String body, boolean success) {
	}

	/**
	 * Creates a relaxed SSL context that trusts all certificates (NOT for
	 * production).
	 */
	private static SSLContext createInsecureSSLContext() {
		try {
			TrustManager[] trustAll = new TrustManager[] { new X509TrustManager() {
				public void checkClientTrusted(X509Certificate[] chain, String authType) {
				}

				public void checkServerTrusted(X509Certificate[] chain, String authType) {
				}

				public X509Certificate[] getAcceptedIssuers() {
					return new X509Certificate[0];
				}
			} };
			SSLContext sc = SSLContext.getInstance("TLS");
			sc.init(null, trustAll, new SecureRandom());
			return sc;
		} catch (Exception e) {
			throw new RuntimeException("Failed to create insecure SSL context", e);
		}
	}

	/**
	 * Synchronous request using Callable.
	 */
	public static Callable<Response> createTask(String url, HttpMethod method, String payload,
			Map<String, String> headers) {
		return () -> sendRequest(url, method, payload, headers);
	}

	/**
	 * Asynchronous request using CompletableFuture.
	 */
	public static CompletableFuture<Response> sendAsyncRequest(String url, HttpMethod method, String payload,
			Map<String, String> headers) {
		try {
			HttpRequest request = buildRequest(url, method, payload, headers);
			return CLIENT.sendAsync(request, HttpResponse.BodyHandlers.ofString()).thenApply(
					response -> new Response(response.statusCode(), response.body(), response.statusCode() / 100 == 2))
					.exceptionally(e -> {
						LOGGER.log(Level.SEVERE, "Async HTTP request failed: " + url, e);
						return new Response(0, e.getMessage(), false);
					});
		} catch (Exception e) {
			LOGGER.log(Level.SEVERE, "Failed to build async request: " + url, e);
			return CompletableFuture.completedFuture(new Response(0, e.getMessage(), false));
		}
	}

	/**
	 * Batch asynchronous requests.
	 */
	public static CompletableFuture<List<Response>> sendBatchAsync(List<RequestData> requests) {
		List<CompletableFuture<Response>> futures = new ArrayList<>();
		for (RequestData data : requests) {
			futures.add(sendAsyncRequest(data.url(), data.method(), data.payload(), data.headers()));
		}
		return CompletableFuture.allOf(futures.toArray(new CompletableFuture[0]))
				.thenApply(v -> futures.stream().map(CompletableFuture::join).toList());
	}

	/**
	 * Synchronous execution helper.
	 */
	private static Response sendRequest(String url, HttpMethod method, String payload, Map<String, String> headers) {
		try {
			HttpRequest request = buildRequest(url, method, payload, headers);
			HttpResponse<String> response = CLIENT.send(request, HttpResponse.BodyHandlers.ofString());
			return new Response(response.statusCode(), response.body(), response.statusCode() / 100 == 2);
		} catch (Exception e) {
			LOGGER.log(Level.SEVERE, "Synchronous HTTP request failed: " + url, e);
			return new Response(0, e.getMessage(), false);
		}
	}

	/**
	 * Build request with appropriate method and headers.
	 */
	private static HttpRequest buildRequest(String url, HttpMethod method, String payload,
			Map<String, String> headers) {
		HttpRequest.Builder builder = HttpRequest.newBuilder().uri(URI.create(url)).timeout(Duration.ofSeconds(60));

		if (headers == null || !headers.containsKey("Content-Type")) {
			builder.header("Content-Type", "application/json");
		}

		if (headers != null) {
			headers.forEach(builder::header);
		}

		return switch (method) {
		case POST -> builder.POST(HttpRequest.BodyPublishers.ofString(payload != null ? payload : "")).build();
		case PUT -> builder.PUT(HttpRequest.BodyPublishers.ofString(payload != null ? payload : "")).build();
		case DELETE ->
			builder.method("DELETE", HttpRequest.BodyPublishers.ofString(payload != null ? payload : "")).build();
		case GET -> builder.GET().build();
		default -> throw new IllegalArgumentException("Unsupported HTTP method: " + method);
		};
	}

	/**
	 * Request input data class for batch operations.
	 */
	public record RequestData(String url, HttpMethod method, String payload, Map<String, String> headers) {
	}

	public static String sendPostRequest(String url, Map<String, String> headers, String requestBody) {
		try {
			// Create an HttpClient instance
			HttpClient client = HttpClient.newHttpClient();

			// Build the HTTP request
			HttpRequest.Builder requestBuilder = HttpRequest.newBuilder().uri(URI.create(url))
					.POST(HttpRequest.BodyPublishers.ofString(requestBody, StandardCharsets.UTF_8));

			// Add headers to the request
			headers.forEach(requestBuilder::header);

			// Build the request
			HttpRequest request = requestBuilder.build();

			// Send the request and get the response
			HttpResponse<String> response = client.send(request, HttpResponse.BodyHandlers.ofString());

			// Handle success or failure
			if (response.statusCode() == 200) {
				LOGGER.info("Request was successful. Response body: " + response.body());
				return response.body();
			} else {
				LOGGER.warning("Request failed with status: " + response.statusCode());
				return "Error: " + response.statusCode();
			}
		} catch (Exception e) {
			LOGGER.log(Level.SEVERE, "Error during HTTP request", e);
			return "Exception: " + e.getMessage();
		}
	}

}
