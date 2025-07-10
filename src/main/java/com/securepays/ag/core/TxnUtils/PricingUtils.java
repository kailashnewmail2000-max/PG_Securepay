package com.securepays.ag.core.TxnUtils;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.text.NumberFormat;
import java.text.ParseException;
import java.util.Locale;
import java.util.Optional;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import com.securepays.ag.daoservice.DaoServiceInternal;
import com.securepays.ag.pgcommons.persistence.entity.Aggregator_Fee_Structure;
import com.securepays.ag.pgcommons.persistence.entity.Merchant;
import com.securepays.ag.pgcommons.persistence.entity.Merchant_Fee_Structure;
import com.securepays.ag.pgcommons.persistence.entity.Merchant_Tech_Config;
import com.securepays.ag.pgcommons.persistence.entity.PG_Fee_Structure;
import com.securepays.ag.pgcommons.persistence.entity.Reseller_Fee_Structure;
import com.securepays.ag.pgcommons.persistence.entity.Transaction_Request;
import com.securepays.ag.pgcommons.spi.persistence.DAOFilter;
import com.securepays.ag.pgcommons.spi.persistence.DAOFilterType;
import com.securepays.ag.pgcommons.spi.persistence.KVR;

@Component
public class PricingUtils {


	public static final BigDecimal HUNDRED = new BigDecimal(100);
	public final DaoServiceInternal daoServiceInternal;

	public PricingUtils(DaoServiceInternal daoServiceInternal) {
		this.daoServiceInternal = daoServiceInternal;

	}

	@Value("${IGST}")
	private String iGst;

	@Value("${CGST}")
	private String cGst;

	@Value("${SGST}")
	private String sGst;

	@Value("${levyServiceTax}")
	private String levyServiceTax;

	/**
	 * @param txnRequest
	 * @return
	 */
	public Merchant_Fee_Structure validateMerchantFeeStructure(Transaction_Request txnRequest) {

		Merchant_Fee_Structure merchant_Fee_Structure = null;
		try {

			DAOFilter mfsFilter = new DAOFilter(DAOFilterType.AND,
					KVR.lessThanEqualsKVR("slab_from", txnRequest.getAmount()),
					KVR.greaterThanEqualsKVR("slab_to", txnRequest.getAmount()),
					KVR.equalsKVR("me_id", txnRequest.getMe_id()), KVR.equalsKVR("pg_id", txnRequest.getPg_id()),
					KVR.equalsKVR("paymode", txnRequest.getPaymode_id()),
					KVR.equalsKVR("scheme_id", txnRequest.getScheme_id()),
					KVR.equalsKVR("ag_id", txnRequest.getAg_id()), KVR.equalsKVR("status", true),
					KVR.equalsKVR("country_code", txnRequest.getCountry_code()),
					KVR.equalsKVR("currency_code", txnRequest.getCurrency_code()),
					KVR.equalsKVR("operating_mode", "D"));

			merchant_Fee_Structure = daoServiceInternal.findOne(Merchant_Fee_Structure.class.getSimpleName(),
					mfsFilter);

			if (merchant_Fee_Structure != null) {
				if (merchant_Fee_Structure.getPercent_value() == null) {
					merchant_Fee_Structure.setPercent_value(BigDecimal.ZERO);
				}
				if (merchant_Fee_Structure.getFixed_value() == null) {
					merchant_Fee_Structure.setFixed_value(BigDecimal.ZERO);
				}
			}
		} catch (Exception e) {

		}

		return merchant_Fee_Structure;

	}

	/**
	 * @param txnRequest
	 * @param merchant
	 * @return
	 * @throws ClassNotFoundException
	 */
	public PG_Fee_Structure validatePGFeeStructure(Transaction_Request txnRequest, Merchant merchant)
			throws ClassNotFoundException {

		PG_Fee_Structure pg_Fee_Structure = null;

		DAOFilter pfsFilter = new DAOFilter(DAOFilterType.AND,
				KVR.lessThanEqualsKVR("slab_from", txnRequest.getAmount()),
				KVR.greaterThanEqualsKVR("slab_to", txnRequest.getAmount()),
				KVR.equalsKVR("pg_id", txnRequest.getPg_id()), KVR.equalsKVR("paymode", txnRequest.getPaymode_id()),
				KVR.equalsKVR("scheme_id", txnRequest.getScheme_id()), KVR.equalsKVR("status", true),
				KVR.equalsKVR("country_code", txnRequest.getCountry_code()),
				KVR.equalsKVR("currency_code", txnRequest.getCurrency_code()), KVR.equalsKVR("operating_mode", "D"),
				KVR.equalsKVR("category_id", merchant.getCategory_id()));

		pg_Fee_Structure = daoServiceInternal.findOne(PG_Fee_Structure.class.getSimpleName(), pfsFilter);

		if (pg_Fee_Structure != null) {
			if (pg_Fee_Structure.getFixed_value() == null) {
				pg_Fee_Structure.setFixed_value(BigDecimal.ZERO);
			}
			if (pg_Fee_Structure.getPercent_value() == null) {
				pg_Fee_Structure.setPercent_value(BigDecimal.ZERO);
			}
			if (pg_Fee_Structure.getBase_rate() == null) {
				pg_Fee_Structure.setBase_rate(BigDecimal.ZERO);
			}
			if (pg_Fee_Structure.getPg_share() == null) {
				pg_Fee_Structure.setPg_share(BigDecimal.ZERO);
			}
			if (pg_Fee_Structure.getAg_share() == null) {
				pg_Fee_Structure.setAg_share(BigDecimal.ZERO);
			}
		}

		return pg_Fee_Structure;
	}

	/**
	 * @param txnRequest
	 * @param merchant
	 * @return
	 */
	public Aggregator_Fee_Structure validateAggFeeStructure(Transaction_Request txnRequest, Merchant merchant) {

		Aggregator_Fee_Structure aggregator_Fee_Structure = null;

		try {

			DAOFilter afsFilter = new DAOFilter(DAOFilterType.AND,
					KVR.lessThanEqualsKVR("slab_from", txnRequest.getAmount()),
					KVR.greaterThanEqualsKVR("slab_to", txnRequest.getAmount()),
					KVR.equalsKVR("pg_id", txnRequest.getPg_id()), KVR.equalsKVR("paymode", txnRequest.getPaymode_id()),
					KVR.equalsKVR("scheme_id", txnRequest.getScheme_id()),
					KVR.equalsKVR("ag_id", txnRequest.getAg_id()), KVR.equalsKVR("status", true),
					KVR.equalsKVR("country_code", txnRequest.getCountry_code()),
					KVR.equalsKVR("currency_code", txnRequest.getCurrency_code()), KVR.equalsKVR("operating_mode", "D"),
					KVR.equalsKVR("category_id", merchant.getCategory_id()));

			aggregator_Fee_Structure = daoServiceInternal.findOne(Aggregator_Fee_Structure.class.getSimpleName(),
					afsFilter);

			if (aggregator_Fee_Structure != null) {
				if (aggregator_Fee_Structure.getPercent_value() == null) {
					aggregator_Fee_Structure.setPercent_value(BigDecimal.ZERO);
				}
				if (aggregator_Fee_Structure.getFixed_value() == null) {
					aggregator_Fee_Structure.setFixed_value(BigDecimal.ZERO);
				}
				if (aggregator_Fee_Structure.getBase_rate() == null) {
					aggregator_Fee_Structure.setBase_rate(BigDecimal.ZERO);
				}

			}
		} catch (Exception e) {
			// TODO: handle exception
		}

		return aggregator_Fee_Structure;

	}

	/**
	 * @param txnRequest
	 * @param merchant
	 * @return
	 */
	public Reseller_Fee_Structure validateReFeeStructure(Transaction_Request txnRequest, Merchant merchant) {

		Reseller_Fee_Structure reseller_Fee_Structure = null;

		try {

			DAOFilter rfsFilter = new DAOFilter(DAOFilterType.AND,
					KVR.lessThanEqualsKVR("slab_from", txnRequest.getAmount()),
					KVR.greaterThanEqualsKVR("slab_to", txnRequest.getAmount()),
					KVR.equalsKVR("pg_id", txnRequest.getPg_id()), KVR.equalsKVR("paymode", txnRequest.getPaymode_id()),
					KVR.equalsKVR("scheme_id", txnRequest.getScheme_id()),
					KVR.equalsKVR("ag_id", txnRequest.getAg_id()), KVR.equalsKVR("status", true),
					KVR.equalsKVR("re_id", merchant.getRe_id()));

			reseller_Fee_Structure = daoServiceInternal.findOne(Reseller_Fee_Structure.class.getSimpleName(),
					rfsFilter);

			if (reseller_Fee_Structure != null) {
				if (reseller_Fee_Structure.getFixed_value() == null) {
					reseller_Fee_Structure.setFixed_value(BigDecimal.ZERO);

				}
				if (reseller_Fee_Structure.getPercent_value() == null) {
					reseller_Fee_Structure.setPercent_value(BigDecimal.ZERO);
				}
				if (reseller_Fee_Structure.getBase_rate() == null) {
					reseller_Fee_Structure.setBase_rate(BigDecimal.ZERO);
				}

				if (reseller_Fee_Structure.getAg_share() == null) {
					reseller_Fee_Structure.setAg_share(BigDecimal.ZERO);
				}

				if (reseller_Fee_Structure.getRe_share() == null) {
					reseller_Fee_Structure.setRe_share(BigDecimal.ZERO);
				}
			}
		} catch (Exception e) {

		}
		return reseller_Fee_Structure;

	}

	public BigDecimal getFeeValue(Merchant_Fee_Structure merchant_Fee_Structure,
			Transaction_Request transaction_Request) {

		BigDecimal fee = merchant_Fee_Structure.getFixed_value().add(
				merchant_Fee_Structure.getPercent_value().divide(HUNDRED).multiply(transaction_Request.getAmount()))
				.setScale(2, RoundingMode.HALF_UP);
		return fee;
	}

	public BigDecimal calculateGstTax(Merchant merchant, Merchant_Tech_Config merchantTechConfig,
			Transaction_Request transactionRequest, BigDecimal fee) {
		try {
			if (!merchant.isSurcharge_flag()) {
				return new BigDecimal("00");
			}
			String paymode = transactionRequest.getPaymode_id();
			BigDecimal thresholdAmount = parseBigDecimal(levyServiceTax);
			BigDecimal cgstRate = parseBigDecimal(cGst);
			BigDecimal sgstRate = parseBigDecimal(sGst);
			BigDecimal igstRate = parseBigDecimal(iGst);

			boolean isCardPayment = isCardPaymentMode(paymode);
			boolean isBelowThreshold = transactionRequest.getAmount().compareTo(thresholdAmount) <= 0;

			boolean applyGstExemption = isCardPayment && isBelowThreshold
					&& Optional.ofNullable(merchantTechConfig).map(Merchant_Tech_Config::isGst_flag).orElse(false);

			if (applyGstExemption) {
				return BigDecimal.ZERO.setScale(2, RoundingMode.HALF_UP);
			}

			if (isIntraStateTransaction(merchant)) {
				BigDecimal cgstAmount = fee.multiply(cgstRate).divide(HUNDRED, 2, RoundingMode.HALF_UP);
				BigDecimal sgstAmount = fee.multiply(sgstRate).divide(HUNDRED, 2, RoundingMode.HALF_UP);
				return cgstAmount.add(sgstAmount).setScale(2, RoundingMode.HALF_UP);
			} else {
				BigDecimal igstAmount = fee.multiply(igstRate).divide(HUNDRED, 2, RoundingMode.HALF_UP);
				return igstAmount.setScale(2, RoundingMode.HALF_UP);
			}

		} catch (NumberFormatException | ParseException e) {
			throw new IllegalArgumentException("Invalid GST rate or threshold amount format", e);
		} catch (Exception e) {
			throw new RuntimeException("Unexpected error while calculating GST tax", e);
		}
	}

	private boolean isCardPaymentMode(String paymode) {
		return "CC".equalsIgnoreCase(paymode) || "DC".equalsIgnoreCase(paymode);
	}

	private boolean isIntraStateTransaction(Merchant merchant) {
		return Optional.ofNullable(merchant).map(Merchant::getState).map(state -> state.equalsIgnoreCase("Uttarakhand"))
				.orElse(false);
	}

	private BigDecimal parseBigDecimal(String value) throws ParseException {
		NumberFormat format = NumberFormat.getNumberInstance(Locale.US);
		format.setGroupingUsed(false);
		return new BigDecimal(format.parse(value).toString());
	}

}
