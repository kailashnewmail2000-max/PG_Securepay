package com.securepays.ag.core.webhookConfig;

import java.nio.charset.Charset;
import java.text.SimpleDateFormat;
import java.util.Calendar;
import java.util.Date;
import java.util.Random;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

public class WebhookConfig {
	private static final Logger LOGGER = LoggerFactory.getLogger(WebhookConfig.class);

	protected String getShortIdentifier() {
		return LOGGER.getName();
	}

	/**
	 * @return
	 */
	public String generatePublishId() {

		LOGGER.info("Started Webhook generatePublishId() method debug");

		int n = 3;
		byte[] array = new byte[256];
		new Random().nextBytes(array);

		String randomString = new String(array, Charset.forName("UTF-8"));

		StringBuffer r = new StringBuffer();

		String AlphaNumericString = randomString.replaceAll("[^A-Za-z0-9]", "");

		for (int k = 0; k < AlphaNumericString.length(); k++) {
			if (Character.isLetter(AlphaNumericString.charAt(k)) && (n > 0)
					|| Character.isDigit(AlphaNumericString.charAt(k)) && (n > 0)) {

				r.append(AlphaNumericString.charAt(k));
				n--;
			}
		}
		Calendar calendar = Calendar.getInstance();
		Date toDate = calendar.getTime();
		SimpleDateFormat ft = new SimpleDateFormat("MMddyyHHmmss-SSS");
		String formatDate = ft.format(toDate);
		LOGGER.info("generatePublishId() method executed & generate Publish_Id : " + r.toString().toUpperCase() + "-"
				+ formatDate);
		return r.toString().toUpperCase() + "-" + formatDate;
	}
}
