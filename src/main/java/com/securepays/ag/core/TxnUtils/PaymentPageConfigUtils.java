package com.securepays.ag.core.TxnUtils;

import java.math.BigDecimal;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

import javax.annotation.PostConstruct;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import com.securepays.ag.core.Bean.PaymentBoxBean;
import com.securepays.ag.core.Bean.PaymentPageConfiBean;
import com.securepays.ag.core.Bean.PaymentbankBeans;
import com.securepays.ag.pgcommons.persistence.entity.Aggregator;
import com.securepays.ag.pgcommons.persistence.entity.Merchant;
import com.securepays.ag.pgcommons.persistence.entity.Merchant_Fee_Structure;
import com.securepays.ag.pgcommons.persistence.entity.PaymentPage_Configuration;
import com.securepays.ag.pgcommons.persistence.entity.Transaction_Request;
import com.securepays.ag.pgcommons.utils.PayGateCryptoUtils;
import com.securepays.ag.pgcommons.utils.PayGateUtilities;

@Component
public class PaymentPageConfigUtils {

	private final String configuredMasterKey;

	private static String masterKey;

	public PaymentPageConfigUtils(@Value("${masterKey}") String configuredMasterKey) {
		this.configuredMasterKey = configuredMasterKey;
	}

	@PostConstruct
	public void init() {
		masterKey = configuredMasterKey;
	}

	/**
	 * @param aggregator
	 * @param merchantFeelist
	 * @param paymentBox
	 * @param transactionRequest
	 * @return
	 */
	public static PaymentBoxBean getPaymnetBoxResponse(Aggregator aggregator,
			List<Merchant_Fee_Structure> merchantFeelist, PaymentPage_Configuration paymentBox,
			Transaction_Request transactionRequest, Merchant merchant) {

		PaymentBoxBean paymentBoxBean = new PaymentBoxBean();

		try {
			BigDecimal surcharge = new BigDecimal("00.00");
			PaymentPageConfiBean paymentPage = getPaymentPage(paymentBox, aggregator);
			Map<String, List<PaymentbankBeans>> result = groupByPaymode(merchantFeelist);
			paymentBoxBean.setAgCode(transactionRequest.getAg_code());
			paymentBoxBean.setAgId(transactionRequest.getAg_id());
			paymentBoxBean.setOrderNumber(transactionRequest.getOrder_no());
			paymentBoxBean.setTransactionRefNumber(transactionRequest.getAg_ref());
			paymentBoxBean.setAmount(transactionRequest.getAmount());
			paymentBoxBean.setSurcharge(surcharge);
			paymentBoxBean.setMeCode(transactionRequest.getMe_code());
			paymentBoxBean.setMeId(transactionRequest.getMe_id());
			paymentBoxBean.setPaymentPageConfi(paymentPage);
			paymentBoxBean.setBankList(result);
			paymentBoxBean.setKey(getMerchantKey(merchant));

		} catch (Exception e) {

		}
		return paymentBoxBean;

	}

	private static String getMerchantKey(Merchant merchant) {
		String key = null;
		try {
			String encKey = PayGateUtilities.getAesKey();
			final String decryptedMasterKey = PayGateCryptoUtils.decrypt(masterKey, encKey);
			final String merchantKey = PayGateCryptoUtils.decrypt(merchant.getEncryption_key(), decryptedMasterKey);

			key = merchantKey;
		} catch (Exception e) {
			// TODO: handle exception
			e.getMessage();
		}
		return key;
	}

	/**
	 * @param paymentBox
	 * @param aggregator
	 * @return
	 */
	private static PaymentPageConfiBean getPaymentPage(PaymentPage_Configuration paymentBox, Aggregator aggregator) {
		PaymentPageConfiBean paymentPageConfiBean = new PaymentPageConfiBean();

		try {

			paymentPageConfiBean.setAgLogo(aggregator.getLogo_url());
			paymentPageConfiBean.setCompanyLogo(paymentBox.getCompany_logo());
			paymentPageConfiBean.setCompanyName(paymentBox.getCompany_name());
			paymentPageConfiBean.setBackgroundColor(paymentBox.getBackground_color());
			paymentPageConfiBean.setButtonColor(paymentBox.getButton_color());
			paymentPageConfiBean.setIconColor(paymentBox.getIcon_color());
			paymentPageConfiBean.setHoverBorderColor(paymentBox.getHover_border_color());
			paymentPageConfiBean.setFontColor(paymentBox.getFont_color());
			paymentPageConfiBean.setCardColor(paymentBox.getCard_color());
			paymentPageConfiBean.setCompanyEmail(paymentBox.getCompany_email());

		} catch (Exception e) {
			// TODO: handle exception
		}

		return paymentPageConfiBean;

	}

	/**
	 * @param merchantList
	 * @return
	 */
	public static Map<String, List<PaymentbankBeans>> groupByPaymode(List<Merchant_Fee_Structure> merchantList) {
		return merchantList.stream()
				.collect(Collectors.groupingBy(Merchant_Fee_Structure::getPaymode,
						Collectors.mapping(
								m -> new PaymentbankBeans(m.getPg_id(), m.getPg_code(), m.getPaymode(), m.getPg_name()),
								Collectors.toList())));
	}

}
