package com.securepays.ag.core.TxnUtils;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.Objects;
import java.util.Queue;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.random.RandomGenerator;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Component;

import com.securepays.ag.core.Bean.TransactionRequestBean;
import com.securepays.ag.daoservice.DaoServiceInternal;
import com.securepays.ag.pgcommons.constants.PGConstants;
import com.securepays.ag.pgcommons.enums.Paymodes;
import com.securepays.ag.pgcommons.persistence.entity.Merchant;
import com.securepays.ag.pgcommons.persistence.entity.Merchant_Velocity;
import com.securepays.ag.pgcommons.persistence.entity.Merchant_Velocity_Rules;
import com.securepays.ag.pgcommons.persistence.entity.Payment_Gateway;
import com.securepays.ag.pgcommons.persistence.entity.Transaction_Decline;
import com.securepays.ag.pgcommons.persistence.entity.Transaction_Request;
import com.securepays.ag.pgcommons.persistence.entity.Transaction_Status;
import com.securepays.ag.pgcommons.persistence.entity.Transaction_Status_History;
import com.securepays.ag.pgcommons.persistence.entity.Transactions;
import com.securepays.ag.pgcommons.persistence.entityService.Transaction_DeclineService;
import com.securepays.ag.pgcommons.persistence.entityService.Transaction_RequestService;
import com.securepays.ag.pgcommons.persistence.entityService.Transaction_StatusService;
import com.securepays.ag.pgcommons.persistence.entityService.Transaction_Status_HistoryService;
import com.securepays.ag.pgcommons.persistence.entityService.TransactionsService;
import com.securepays.ag.pgcommons.spi.persistence.DAOFilter;
import com.securepays.ag.pgcommons.spi.persistence.DAOFilterType;
import com.securepays.ag.pgcommons.spi.persistence.KVR;
import com.securepays.ag.pgcommons.utils.VelocityValidation;

@Component
public class MerchantTxnUtilities {

	private static final Logger logger = LoggerFactory.getLogger(MerchantTxnUtilities.class);
	private static final int LETTERS_LENGTH = 8;
	private static final int DIGITS_LENGTH = 12;
	private static final String LETTERS = "ABCDEFGHIJKLMNOPQRSTUVWXYZ";
	private static final String DIGITS = "0123456789";
	private static final RandomGenerator random = RandomGenerator.getDefault();
	private static final Set<String> uniqueSet = ConcurrentHashMap.newKeySet();
	private static final Queue<String> uniqueQueue = new ConcurrentLinkedQueue<>();
	
	private final DaoServiceInternal daoServiceInternal;
	private final Transaction_RequestService transactionRequestService;
	private final Transaction_StatusService transaction_StatusService;
	private final Transaction_Status_HistoryService transactionStatusHistoryService;
	private final TransactionsService transactionsService;
	private final Transaction_DeclineService transactionDeclineService;

	public MerchantTxnUtilities(DaoServiceInternal daoServiceInternal,
			Transaction_RequestService transactionRequestService, Transaction_StatusService transaction_StatusService,
			Transaction_Status_HistoryService transactionStatusHistoryService,
			Transaction_DeclineService transactionDeclineService, TransactionsService transactionsService) {
		this.daoServiceInternal = daoServiceInternal;
		this.transactionRequestService = transactionRequestService;
		this.transaction_StatusService = transaction_StatusService;
		this.transactionStatusHistoryService = transactionStatusHistoryService;
		this.transactionDeclineService = transactionDeclineService;
		this.transactionsService = transactionsService;
	}

	/**
	 * @return
	 */
	@Async
	private static String generateUniqueAgRef() {
		String id;
		do {
			StringBuilder sb = new StringBuilder();

			for (int i = 0; i < LETTERS_LENGTH; i++) {
				int index = random.nextInt(LETTERS.length());
				sb.append(LETTERS.charAt(index));
			}

			sb.append('-');

			for (int i = 0; i < DIGITS_LENGTH; i++) {
				int index = random.nextInt(DIGITS.length());
				sb.append(DIGITS.charAt(index));
			}

			id = sb.toString();
		} while (!uniqueSet.add(id));

		uniqueQueue.offer(id);

		return id;
	}

	protected String getShortIdentifier() {
		return logger.getName();
	}

	/**
	 * @return
	 */
	public String getUniqueAgRef() {
		try {
			String agRef;
			Transaction_Request transactionRequest;

			do {
				agRef = generateUniqueAgRef();
				DAOFilter trFilter = new DAOFilter(DAOFilterType.AND, KVR.eq(Transaction_Request.Fields.ag_ref, agRef));

				transactionRequest = daoServiceInternal.findOne(Transaction_Request.class.getSimpleName(), trFilter);

			} while (transactionRequest != null);

			return agRef;
		} catch (Exception e) {
			e.printStackTrace();
			return null;
		}
	}

	/**
	 * @param paymentRequest
	 * @param merchant
	 * @param requestrIP
	 * @param ip
	 * @param channel
	 * @param fingerprint
	 * @param paymentGateway
	 * @return
	 */
	public Transaction_Request createRequest(TransactionRequestBean paymentRequest, Merchant merchant,
			String requestrIP, String ip, String channel, String fingerprint, Payment_Gateway paymentGateway) {
		try {
			Transaction_Request request = new Transaction_Request();
			request.setMe_code(merchant.getCode());
			request.setMe_id(merchant.getId());
			request.setAg_id(merchant.getAg_id());
			request.setAg_code(merchant.getAg_code());
			request.setAg_ref(getUniqueAgRef());
			request.setOrder_no(paymentRequest.getOrderNumber());
			request.setAmount(paymentRequest.getAmount());
			request.setCountry_code(paymentRequest.getCountryCode());
			request.setCurrency_code(paymentRequest.getCurrencyCode());
			request.setSuccess_url(paymentRequest.getResponseUrl());
			request.setFailure_url(paymentRequest.getWebhookUrl());
			request.setChannel(channel);
			request.setScheme_id(7);
			if (paymentGateway == null) {
				request.setPg_id("");
				request.setPg_code(0);
			} else {
				request.setPg_id(paymentGateway.getId());
				request.setPg_code(paymentGateway.getCode());
			}
			request.setIp_address(requestrIP + "|" + ip);
			request.setBrowserFingarprint(fingerprint);
			request.setCust_name(paymentRequest.getCustomerDetails().getCustomerFirstName() + " "
					+ paymentRequest.getCustomerDetails().getCustomerLastName());
			request.setMobile_no(paymentRequest.getCustomerDetails().getMobileNumber());
			request.setEmail_id(paymentRequest.getCustomerDetails().getEmailId());
			request.setAddress_count(
					paymentRequest.getShippingDetails() != null ? paymentRequest.getShippingDetails().getAddressCount()
							: 0);
			request.setShip_city(
					paymentRequest.getShippingDetails() != null ? paymentRequest.getShippingDetails().getShippingCity()
							: null);
			request.setShip_address(paymentRequest.getShippingDetails() != null
					? paymentRequest.getShippingDetails().getShippingAddress()
					: null);
			request.setShip_state(
					paymentRequest.getShippingDetails() != null ? paymentRequest.getShippingDetails().getShippingState()
							: null);
			request.setShip_country(paymentRequest.getShippingDetails() != null
					? paymentRequest.getShippingDetails().getShippingCountry()
					: null);
			request.setShip_zip(
					paymentRequest.getShippingDetails() != null ? paymentRequest.getShippingDetails().getShippingZip()
							: null);
			request.setShip_days(
					paymentRequest.getShippingDetails() != null ? paymentRequest.getShippingDetails().getShippingDays()
							: null);

			request.setItem_category(
					paymentRequest.getItemDetails() != null ? paymentRequest.getItemDetails().getItemCategory() : null);
			request.setItem_count(
					paymentRequest.getItemDetails() != null ? paymentRequest.getItemDetails().getItemCount() : 0);
			request.setItem_value(
					paymentRequest.getItemDetails() != null ? paymentRequest.getItemDetails().getItemValue() : null);

			request.setBill_address(
					paymentRequest.getBillingDetails() != null ? paymentRequest.getBillingDetails().getBillAddress()
							: null);
			request.setBill_city(
					paymentRequest.getBillingDetails() != null ? paymentRequest.getBillingDetails().getBillCity()
							: null);
			request.setBill_state(
					paymentRequest.getBillingDetails() != null ? paymentRequest.getBillingDetails().getBillState()
							: null);
			request.setBill_country(
					paymentRequest.getBillingDetails() != null ? paymentRequest.getBillingDetails().getBillCountry()
							: null);
			request.setBill_zip(
					paymentRequest.getBillingDetails() != null ? paymentRequest.getBillingDetails().getBillZip()
							: null);

			request.setPaymode_id(
					paymentRequest.getPaymentInfo() != null ? paymentRequest.getPaymentInfo().getPaymode() : null);

			request.setUdf_1(paymentRequest.getMetaInfo() != null ? paymentRequest.getMetaInfo().getUdf_1() : null);
			request.setUdf_2(paymentRequest.getMetaInfo() != null ? paymentRequest.getMetaInfo().getUdf_2() : null);
			request.setUdf_3(paymentRequest.getMetaInfo() != null ? paymentRequest.getMetaInfo().getUdf_3() : null);
			request.setUdf_4(paymentRequest.getMetaInfo() != null ? paymentRequest.getMetaInfo().getUdf_4() : null);
			request.setUdf_5(paymentRequest.getMetaInfo() != null ? paymentRequest.getMetaInfo().getUdf_5() : null);

			return daoServiceInternal.create(transactionRequestService, request, getShortIdentifier(),
					PGConstants.CUD_BY);

		} catch (Exception e) {
			// TODO: handle exception
			e.printStackTrace();
		}

		return null;
	}

	/**
	 * @param txnRequest
	 * @param status
	 * @param subStatus
	 * @param pgRef
	 * @return
	 */
	public Transaction_Status createtxnStatus(Transaction_Request txnRequest, String status, String subStatus,
			String pgRef) {

		try {
			Transaction_Status txnStatus = new Transaction_Status();

			txnStatus.setAg_code(txnRequest.getAg_code() != null ? txnRequest.getAg_code() : "");
			txnStatus.setAg_id(txnRequest.getAg_id() != null ? txnRequest.getAg_id() : "");
			txnStatus.setMe_id(txnRequest.getMe_id() != null ? txnRequest.getMe_id() : "");
			txnStatus.setMe_code(txnRequest.getMe_code() != null ? txnRequest.getMe_code() : "");
			txnStatus.setAg_ref(txnRequest.getAg_ref() != null ? txnRequest.getAg_ref() : "");
			txnStatus.setOrder_no(txnRequest.getOrder_no() != null ? txnRequest.getOrder_no() : "");
			txnStatus.setPaymode(txnRequest.getPaymode_id() != null ? txnRequest.getPaymode_id() : "");
			txnStatus.setStatus(status != null ? status : "");
			txnStatus.setPg_code(txnRequest.getPg_code() != null ? txnRequest.getPg_code() : 00);
			txnStatus.setPg_id(txnRequest.getPg_id() != null ? txnRequest.getPg_id() : "");
			txnStatus.setSub_status(subStatus != null ? subStatus : "");
			txnStatus.setPayment_instrument(
					txnRequest.getPayment_instrument() != null ? txnRequest.getPayment_instrument() : "");
			txnStatus.setCreation_date(
					txnRequest.getCreation_date() != null ? txnRequest.getCreation_date() : LocalDateTime.now());
			txnStatus.setPg_ref(pgRef != null ? pgRef : "");

			Transaction_Status afterSave = daoServiceInternal.create(transaction_StatusService, txnStatus,
					getShortIdentifier(), PGConstants.CUD_BY);

			saveTxnStatusHistory(afterSave);

			return afterSave;

		} catch (Exception e) {
			// TODO: handle exception
		}
		return null;

	}

	// TRANSACTION_STATUS_HISTORY

	/**
	 * @param txnStatus
	 */
	private void saveTxnStatusHistory(Transaction_Status txnStatus) {

		try {
			Transaction_Status_History txnStatusHistory = new Transaction_Status_History();

			txnStatusHistory.setAg_code(Objects.requireNonNullElse(txnStatus.getAg_code(), ""));
			txnStatusHistory.setAg_id(Objects.requireNonNullElse(txnStatus.getAg_id(), ""));
			txnStatusHistory.setMe_id(Objects.requireNonNullElse(txnStatus.getMe_id(), ""));
			txnStatusHistory.setMe_code(Objects.requireNonNullElse(txnStatus.getMe_code(), ""));
			txnStatusHistory.setAg_ref(Objects.requireNonNullElse(txnStatus.getAg_ref(), ""));
			txnStatusHistory.setOrder_no(Objects.requireNonNullElse(txnStatus.getOrder_no(), ""));
			txnStatusHistory.setPaymode(Objects.requireNonNullElse(txnStatus.getPaymode(), ""));
			txnStatusHistory.setStatus(Objects.requireNonNullElse(txnStatus.getStatus(), ""));
			txnStatusHistory.setPg_code(Objects.requireNonNullElse(txnStatus.getPg_code(), 0));
			txnStatusHistory.setPg_id(Objects.requireNonNullElse(txnStatus.getPg_id(), ""));
			txnStatusHistory.setSub_status(Objects.requireNonNullElse(txnStatus.getSub_status(), ""));
			txnStatusHistory.setPayment_instrument(Objects.requireNonNullElse(txnStatus.getPayment_instrument(), ""));
			txnStatusHistory
					.setCreation_date(Objects.requireNonNullElse(txnStatus.getCreation_date(), LocalDateTime.now()));
			txnStatusHistory.setPg_ref(Objects.requireNonNullElse(txnStatus.getPg_ref(), ""));
			txnStatusHistory.setCust_ref(Objects.requireNonNullElse(txnStatus.getCust_ref(), ""));
			txnStatusHistory.setRemarks(Objects.requireNonNullElse(txnStatus.getRemarks(), ""));

			daoServiceInternal.create(transactionStatusHistoryService, txnStatusHistory, getShortIdentifier(),
					PGConstants.CUD_BY);

		} catch (Exception e) {
			// TODO: handle exception
		}
	}

	/**
	 * @param txnRequest
	 * @param merchant
	 * @return
	 */
	public String velocityValidations(Transaction_Request txnRequest, Merchant merchant) {
		try {
			DAOFilter mFilter = new DAOFilter(DAOFilterType.AND, KVR.eq("me_id", merchant.getId()));

			Merchant_Velocity_Rules merchantVelocityRules = daoServiceInternal
					.findOne(Merchant_Velocity_Rules.class.getSimpleName(), mFilter);

			Merchant_Velocity merchantVelocity = daoServiceInternal.findOne(Merchant_Velocity.class.getSimpleName(),
					mFilter);

			VelocityValidation velocityValidation = new VelocityValidation();

			return velocityValidation.validate(txnRequest, merchantVelocityRules, merchantVelocity);

		} catch (Exception e) {
			// TODO: handle exception
		}

		return null;

	}

	/**
	 * @param txnRequest
	 * @param messge
	 */
	public void saveTransactionDecline(Transaction_Request txnRequest, String messge) {

		try {
			Transaction_Decline txnDecline = new Transaction_Decline();

			txnDecline.setAgRef(txnRequest.getAg_ref());
			txnDecline.setOrderNo(txnRequest.getOrder_no());
			txnDecline.setErrorMessage(messge);

			daoServiceInternal.create(transactionDeclineService, txnDecline, getShortIdentifier(), PGConstants.CUD_BY);
		} catch (Exception e) {
			// TODO: handle exception
		}

	}

	/**
	 * @param transaction_Request
	 * @param fee
	 * @return
	 */
	public Transactions saveTransactions(Transaction_Request transaction_Request, BigDecimal fee,
			BigDecimal surcharge) {

		try {

			Transactions transactions = new Transactions();
			transactions.setAg_ref(transaction_Request.getAg_ref());
			transactions.setAg_id(transaction_Request.getAg_id());
			transactions.setAg_code(transaction_Request.getAg_code());
			transactions.setMe_id(transaction_Request.getMe_id());
			transactions.setCountry_code(transaction_Request.getCountry_code());
			transactions.setCurrency_code(transaction_Request.getCurrency_code());
			transactions.setOrder_no(transaction_Request.getOrder_no());
			transactions.setAmount(transaction_Request.getAmount());
			transactions.setFee(fee);
			transactions.setSurcharge(surcharge);
			transactions.setCreation_date(LocalDateTime.now());
			transactions.setPaymode_id(transaction_Request.getPaymode_id());

			transactions.setPg_id(transaction_Request.getPg_id() == null ? null : transaction_Request.getPg_id());
			transactions.setPg_code(transaction_Request.getPg_code() == null ? null : transaction_Request.getPg_code());

			if (transactions.getPg_id().equalsIgnoreCase("0")) {
				transactions.setPg_id("1");
			}
			if (transactions.getPaymode_id() == null) {
				transactions.setPaymode_id(Paymodes.CC.toString());
			}
			return daoServiceInternal.create(transactionsService, transactions, getShortIdentifier(),
					PGConstants.CUD_BY);

		} catch (Exception e) {
			// TODO: handle exception
			e.printStackTrace();
		}
		return null;

	}

	/**
	 * @param request
	 * @return
	 */
	public Transaction_Request updateTransactionRequest(Transaction_Request request) {

		try {

			return daoServiceInternal.update(transactionRequestService, request.getId(), request, getShortIdentifier(),
					PGConstants.CUD_BY);

		} catch (Exception e) {
			// TODO: handle exception
		}
		return null;
	}

}
