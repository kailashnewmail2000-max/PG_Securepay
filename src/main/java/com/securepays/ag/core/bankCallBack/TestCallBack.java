package com.securepays.ag.core.bankCallBack;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestMethod;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

import com.google.gson.JsonObject;
import com.securepays.ag.core.TxnUtils.MongoDbUtils;
import com.securepays.ag.core.webhookConfig.TransactionWebhookSender;
import com.securepays.ag.pgcommons.persistence.entity.Transaction_Status;
import com.securepays.ag.pgcommons.persistence.entity.Transactions;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpSession;

@Controller
@RequestMapping("/v1")
public class TestCallBack {

	private static final Logger LOGGER = LoggerFactory.getLogger(PayPointCallBackResponse.class);

	protected String getShortIdentifier() {
		return LOGGER.getName();
	}

	@Autowired
	private MongoDbUtils mongoDbUtils;

	@Autowired
	private TransactionWebhookSender transactionWebhookSender;

	@RequestMapping(value = "/test", method = { RequestMethod.GET,
			RequestMethod.POST }, headers = "Accept=application/json")
	public ResponseEntity<String> callBackResponse(HttpServletRequest request, HttpServletResponse response,
			HttpSession session, final RedirectAttributes redirectAttributes) {

		LOGGER.info("payPointUPIResponse:::payPointUPIResponse:::START");

		BufferedReader in = null;
		StringBuilder callBackResponse = new StringBuilder();
		JsonObject res = new JsonObject();
		try {

			in = new BufferedReader(new InputStreamReader(request.getInputStream()));
			String inputLine;

			while ((inputLine = in.readLine()) != null) {
				callBackResponse.append(inputLine);
			}

		} catch (Exception e) {
			e.printStackTrace();
		} finally {
			if (null != in) {
				try {
					in.close();
				} catch (IOException e) {
				}
			}
		}

		if (null == callBackResponse || callBackResponse.length() == 0) {
			res.addProperty("status", "FAIL");
			LOGGER.info("payPointUPIResponse::::::Yas bank CALLBACK RESPONSE:::" + res.toString());
			return new ResponseEntity<String>(res.toString(), HttpStatus.OK);
		}
		try {

			String webhookUrl = "https://webhook.site/a20586aa-d731-4f20-a791-ad28e8415a7e";

			// 20123571665673490331

			Transactions txnRequest = mongoDbUtils.fetchTransactions("20123571665673490331");

			Transaction_Status txnStatus = mongoDbUtils.fetchTransactionStatus("20123571665673490331");

			transactionWebhookSender.sendWebhook(txnRequest, txnStatus);

			LOGGER.info("payPointUPIResponse::::::Yas bank CALLBACK RESPONSE:::" + callBackResponse.toString());

		} catch (Exception e) {
			// TODO: handle exception
		}
		res.addProperty("status", "SUCCESS");
		return new ResponseEntity<String>(res.toString(), HttpStatus.OK);

	}

}
