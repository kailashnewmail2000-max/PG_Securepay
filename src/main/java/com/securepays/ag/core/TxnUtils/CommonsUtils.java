package com.securepays.ag.core.TxnUtils;

import java.io.IOException;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.Arrays;
import java.util.Base64;
import java.util.HashMap;
import java.util.Iterator;
import java.util.Map;
import java.util.regex.Pattern;

import javax.crypto.Cipher;
import javax.crypto.spec.SecretKeySpec;

import org.json.JSONObject;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.securepays.ag.pgcommons.persistence.entity.Transactions;

import jakarta.servlet.http.HttpServletRequest;

public class CommonsUtils {
	private static final String ALGORITHM = "AES/ECB/PKCS5Padding";

	private static final String unknown = "unknown";

	/**
	 * @param transactions
	 * @return
	 */
	public static String getTotalAmount(Transactions transactions) {
		if (transactions == null)
			return "0.00";

		BigDecimal amount = transactions.getAmount();
		BigDecimal surcharge = transactions.getSurcharge();

		if (amount == null || surcharge == null) {
			return "0.00";
		}

		BigDecimal total = amount.add(surcharge);
		return total.toPlainString();
	}

	/**
	 * @param qrObject
	 * @param checkSumKey
	 * @return
	 * @throws IOException
	 * @FIXIM for Evok QR
	 */
	public static String generateQRChecksum(JSONObject qrObject, String checkSumKey) throws IOException {
		StringBuilder concatenatedString = new StringBuilder();

		try {
			appendIfPresent(concatenatedString, qrObject, "source");
			appendIfPresent(concatenatedString, qrObject, "channel");
			appendIfPresent(concatenatedString, qrObject, "extTransactionId");
			appendIfPresent(concatenatedString, qrObject, "sid");
			appendIfPresent(concatenatedString, qrObject, "terminalId");
			appendIfPresent(concatenatedString, qrObject, "amount");
			appendIfPresent(concatenatedString, qrObject, "type");
			appendIfPresent(concatenatedString, qrObject, "remark");
			appendIfPresent(concatenatedString, qrObject, "minAmount");
			appendIfPresent(concatenatedString, qrObject, "receipt");
			appendIfPresent(concatenatedString, qrObject, "param1");
			appendIfPresent(concatenatedString, qrObject, "param2");
			appendIfPresent(concatenatedString, qrObject, "param3");

			System.out.println("Concatenated string for checksum: " + concatenatedString);
		} catch (Exception e) {
			System.err.println("Error while generating QR checksum: ");
			e.printStackTrace(System.err);
		}

		return generateChecksumMerchant(concatenatedString.toString(), checkSumKey);
	}

	/**
	 * @param builder
	 * @param jsonObject
	 * @param key
	 */
	private static void appendIfPresent(StringBuilder builder, JSONObject jsonObject, String key) {
		// Use opt() to avoid the exception if the key is not found
		Object value = jsonObject.opt(key);

		// Check if value is not null or empty
		if (value != null && !value.toString().trim().isEmpty()) {
			builder.append(value.toString().trim());
		}
	}

	/**
	 * @param concatenatedString
	 * @param checksumKey
	 * @return
	 * @throws IOException
	 */
	private static String generateChecksumMerchant(String concatenatedString, String checksumKey) throws IOException {
		String inputString = concatenatedString + checksumKey;
		StringBuilder sb = new StringBuilder();

		try {
			MessageDigest md = MessageDigest.getInstance("SHA-256");
			md.update(inputString.getBytes());
			byte[] byteData = md.digest();

			for (byte b : byteData) {
				sb.append(String.format("%02x", b));
			}

		} catch (NoSuchAlgorithmException e) {
			throw new IOException("SHA-256 algorithm not found", e);
		}

		return sb.toString();
	}

	/**
	 * @param input
	 * @param delimiter
	 * @param keyValueSeparator
	 * @return
	 */
	public static Map<String, String> parseKeyValuePairs(String input, String delimiter, String keyValueSeparator) {
		Map<String, String> result = new HashMap<>();

		if (input == null || input.trim().isEmpty()) {
			return result;
		}

		if (delimiter == null || keyValueSeparator == null || delimiter.isEmpty() || keyValueSeparator.isEmpty()) {
			throw new IllegalArgumentException("Delimiter and key-value separator must not be null or empty.");
		}

		String[] keyValuePairs = input.split(Pattern.quote(delimiter));

		for (String pair : keyValuePairs) {
			String[] keyValue = pair.split(Pattern.quote(keyValueSeparator));

			if (keyValue.length == 2) {
				String key = keyValue[0].trim();
				String value = keyValue[1].trim();

				if (key.isEmpty() || value.isEmpty()) {
				} else {
					result.put(key, value);
				}
			} else {
			}
		}

		return result;
	}

	/**
	 * @param strToEncrypt
	 * @param secret
	 * @return
	 */
	public static String encrypt(String strToEncrypt, String secret) {
		try {
			SecretKeySpec secretKey = getSecretKey(secret);
			Cipher cipher = Cipher.getInstance(ALGORITHM);
			cipher.init(Cipher.ENCRYPT_MODE, secretKey);
			byte[] encryptedBytes = cipher.doFinal(strToEncrypt.getBytes(StandardCharsets.UTF_8));
			return Base64.getEncoder().encodeToString(encryptedBytes);
		} catch (Exception e) {
			e.printStackTrace();
			return null;
		}
	}

	/**
	 * @param myKey
	 * @return
	 */
	private static SecretKeySpec getSecretKey(String myKey) {
		try {
			byte[] keyBytes = myKey.getBytes(StandardCharsets.UTF_8);
			MessageDigest sha = MessageDigest.getInstance("SHA-256");
			keyBytes = sha.digest(keyBytes);
			keyBytes = Arrays.copyOf(keyBytes, 16);
			return new SecretKeySpec(keyBytes, "AES");
		} catch (NoSuchAlgorithmException e) {
			throw new RuntimeException("Error generating AES key", e);
		}
	}

	/**
	 * @param responseString
	 * @param encryptKey
	 * @return
	 */
	public static String decryptResponse(String responseString, String encryptKey) {
		try {
			Cipher cipher = Cipher.getInstance(ALGORITHM);
			cipher.init(Cipher.DECRYPT_MODE, getSecretKey(encryptKey));

			byte[] decodedBytes = Base64.getDecoder().decode(responseString);
			byte[] decryptedBytes = cipher.doFinal(decodedBytes);

			return new String(decryptedBytes, StandardCharsets.UTF_8);
		} catch (Exception e) {
			e.printStackTrace();
			return null;
		}
	}

	/**
	 * @param str
	 * @return
	 */
	public static boolean isNullOrEmpty(String str) {
		return str == null || str.trim().isEmpty();
	}

	/**
	 * @param jsonString
	 * @return
	 */
	public static Map<String, String> parseJson(String jsonString) {
		Map<String, String> resultMap = new HashMap<>();

		try {
			ObjectMapper objectMapper = new ObjectMapper();
			JsonNode rootNode = objectMapper.readTree(jsonString);

			Iterator<Map.Entry<String, JsonNode>> fields = rootNode.fields();
			while (fields.hasNext()) {
				Map.Entry<String, JsonNode> field = fields.next();
				String key = field.getKey();
				JsonNode valueNode = field.getValue();

				String value = null;
				if (valueNode.isNull()) {
					value = "null";
				} else if (valueNode.isArray()) {
					value = valueNode.toString();
				} else if (valueNode.isTextual()) {
					value = valueNode.asText();
				}

				if (value == null || value.trim().isEmpty()) {
					resultMap.put(key, "null or empty");
				} else {
					resultMap.put(key, value);
				}
			}

		} catch (IOException e) {
			resultMap.put("error", "Error parsing JSON: " + e.getMessage());
		}

		return resultMap;
	}

	/**
	 * @param request
	 * @return
	 */
	public static String getRequestIp(HttpServletRequest request) {
		return request != null ? showIPData(request) : "unknown-ip";
	}

	/**
	 * @param request
	 * @return
	 */
	public static String getRequestUserAgent(HttpServletRequest request) {
		return request != null ? request.getHeader("User-Agent") : "unknown-agent";
	}

	/**
	 * @param request
	 * @return
	 */
	private static String showIPData(HttpServletRequest request) {
		String ip = request.getHeader("client-ip");
		if (ip == null || ip.length() == 0 || unknown.equalsIgnoreCase(ip)) {
			ip = request.getHeader("X-Forwarded-For");
		}
		if (ip == null || ip.length() == 0 || unknown.equalsIgnoreCase(ip)) {
			ip = request.getHeader("Proxy-Client-IP");
		}
		if (ip == null || ip.length() == 0 || unknown.equalsIgnoreCase(ip)) {
			ip = request.getHeader("WL-Proxy-Client-IP");
		}
		if (ip == null || ip.length() == 0 || unknown.equalsIgnoreCase(ip)) {
			ip = request.getHeader("HTTP_X_FORWARDED_FOR");
		}
		if (ip == null || ip.length() == 0 || unknown.equalsIgnoreCase(ip)) {
			ip = request.getHeader("HTTP_X_FORWARDED");
		}
		if (ip == null || ip.length() == 0 || unknown.equalsIgnoreCase(ip)) {
			ip = request.getHeader("HTTP_X_CLUSTER_CLIENT_IP");
		}
		if (ip == null || ip.length() == 0 || unknown.equalsIgnoreCase(ip)) {
			ip = request.getHeader("HTTP_CLIENT_IP");
		}
		if (ip == null || ip.length() == 0 || unknown.equalsIgnoreCase(ip)) {
			ip = request.getHeader("HTTP_FORWARDED_FOR");
		}
		if (ip == null || ip.length() == 0 || unknown.equalsIgnoreCase(ip)) {
			ip = request.getHeader("HTTP_FORWARDED");
		}
		if (ip == null || ip.length() == 0 || unknown.equalsIgnoreCase(ip)) {
			ip = request.getHeader("HTTP_VIA");
		}
		if (ip == null || ip.length() == 0 || unknown.equalsIgnoreCase(ip)) {
			ip = request.getHeader("REMOTE_ADDR");
		}
		if (ip == null || ip.length() == 0 || unknown.equalsIgnoreCase(ip)) {
			ip = request.getRemoteAddr();
		}

		return ip;
	}

}
