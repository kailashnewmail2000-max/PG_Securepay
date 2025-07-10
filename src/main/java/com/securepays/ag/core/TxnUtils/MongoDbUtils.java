package com.securepays.ag.core.TxnUtils;

import java.time.LocalDateTime;
import java.util.Date;
import java.util.List;
import java.util.Objects;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

import com.securepays.ag.daoservice.DaoServiceInternal;
import com.securepays.ag.pgcommons.constants.PGConstants;
import com.securepays.ag.pgcommons.persistence.entity.Aggregator;
import com.securepays.ag.pgcommons.persistence.entity.BaseFeeStructure;
import com.securepays.ag.pgcommons.persistence.entity.Merchant;
import com.securepays.ag.pgcommons.persistence.entity.Merchant_Fee_Structure;
import com.securepays.ag.pgcommons.persistence.entity.Merchant_Pg_Mcc;
import com.securepays.ag.pgcommons.persistence.entity.Merchant_Tech_Config;
import com.securepays.ag.pgcommons.persistence.entity.PaymentPage_Configuration;
import com.securepays.ag.pgcommons.persistence.entity.Payment_Gateway;
import com.securepays.ag.pgcommons.persistence.entity.Pg_Card_Bin;
import com.securepays.ag.pgcommons.persistence.entity.Transaction_PG_Response;
import com.securepays.ag.pgcommons.persistence.entity.Transaction_Request;
import com.securepays.ag.pgcommons.persistence.entity.Transaction_Status;
import com.securepays.ag.pgcommons.persistence.entity.Transaction_Status_History;
import com.securepays.ag.pgcommons.persistence.entity.Transactions;
import com.securepays.ag.pgcommons.persistence.entityService.Transaction_PG_ResponseService;
import com.securepays.ag.pgcommons.persistence.entityService.Transaction_StatusService;
import com.securepays.ag.pgcommons.persistence.entityService.Transaction_Status_HistoryService;
import com.securepays.ag.pgcommons.spi.persistence.BaseEntity;
import com.securepays.ag.pgcommons.spi.persistence.DAOFilter;
import com.securepays.ag.pgcommons.spi.persistence.DAOFilterType;
import com.securepays.ag.pgcommons.spi.persistence.KVR;
import com.securepays.ag.pgcommons.utils.DateUtils;

@Component
public class MongoDbUtils {
	private static final Logger logger = LoggerFactory.getLogger(MongoDbUtils.class);

	protected String getShortIdentifier() {
		return logger.getName();
	}

	public final DaoServiceInternal daoServiceInternal;

	public MongoDbUtils(DaoServiceInternal daoServiceInternal) {
		this.daoServiceInternal = daoServiceInternal;

	}

	@Autowired
	private Transaction_PG_ResponseService transaction_PG_ResponseService;

	@Autowired
	private Transaction_StatusService transaction_StatusService;

	@Autowired
	private Transaction_Status_HistoryService transactionStatusHistoryService;

	public Transaction_Status getTransactionStatus(String meId, String agRef) {
		if (meId == null || meId.trim().isEmpty() || agRef == null || agRef.trim().isEmpty()) {
			throw new IllegalArgumentException("meId and agRef must not be null or blank");
		}
		try {

			DAOFilter tsFilter = new DAOFilter(DAOFilterType.AND);
			tsFilter.addKVR(KVR.eq(Transaction_Status.Fields.me_id, meId));
			tsFilter.addKVR(KVR.eq(Transaction_Status.Fields.ag_ref, agRef));

			return daoServiceInternal.findOne(Transaction_Status.class.getSimpleName(), tsFilter);
		} catch (Exception e) {
			// TODO: handle exception
		}

		return null;
	}

	public Transaction_Request getTransactionRequest(String agRef) {

		if (agRef == null || agRef.trim().isEmpty()) {
			throw new IllegalArgumentException("agRef must not be null or blank");
		}
		try {
			DAOFilter trFilter = new DAOFilter(DAOFilterType.AND, KVR.eq(Transaction_Request.Fields.ag_ref, agRef));
			return daoServiceInternal.findOne(Transaction_Request.class.getSimpleName(), trFilter);
		} catch (Exception e) {
			// TODO: handle exception
		}

		return null;

	}

	public Merchant findMerchant(String meId) {
		if (meId == null || meId.trim().isEmpty()) {
			return null;
		}
		try {

			DAOFilter merchantFilter = new DAOFilter(DAOFilterType.AND);
			merchantFilter.addKVR(KVR.eq(BaseEntity.Fields.id, meId));
			merchantFilter.addKVR(KVR.eq(Merchant.Fields.status, true));
			merchantFilter.addKVR(KVR.eq(Merchant.Fields.auth_status, true));

			return daoServiceInternal.findOne(Merchant.class.getSimpleName(), merchantFilter);

		} catch (Exception e) {
			// TODO: handle exception
		}

		return null;

	}

	public Payment_Gateway findPaymentGateway(String code) {

		if (code == null || code.trim().isEmpty()) {
			return null;
		}
		try {
			DAOFilter pgFilter = new DAOFilter(DAOFilterType.AND,
					KVR.eq(Payment_Gateway.Fields.code, Integer.parseInt(code)));
			return daoServiceInternal.findOne(Payment_Gateway.class.getSimpleName(), pgFilter);
		} catch (Exception e) {
			// TODO: handle exception
		}

		return null;

	}

	public Pg_Card_Bin getCardBin(String bin) {
		if (bin == null || bin.isBlank()) {
			return null;
		}
		try {
			DAOFilter binFilter = new DAOFilter(DAOFilterType.AND,
					KVR.eq(Pg_Card_Bin.Fields.card_bin, Integer.parseInt(bin)));
			return daoServiceInternal.findOne(Pg_Card_Bin.class.getSimpleName(), binFilter);

		} catch (Exception e) {
			// TODO: handle exception
		}
		return null;

	}

	/**
	 * @param txnRequest
	 * @return
	 */
	public List<Merchant_Fee_Structure> checkMerchantFee(Transaction_Request txnRequest) {
		if (txnRequest == null) {
			return null;
		}
		try {
			DAOFilter meFeeFilter = new DAOFilter(DAOFilterType.AND);
			meFeeFilter.addKVR(KVR.eq(Merchant_Fee_Structure.Fields.me_id, txnRequest.getMe_id()));
			meFeeFilter.addKVR(KVR.eq(Merchant_Fee_Structure.Fields.ag_id, txnRequest.getAg_id()));
			meFeeFilter.addKVR(KVR.eq(BaseFeeStructure.Fields.country_code, txnRequest.getCountry_code()));
			meFeeFilter.addKVR(KVR.eq(BaseFeeStructure.Fields.currency_code, txnRequest.getCurrency_code()));
			meFeeFilter.addKVR(KVR.eq(BaseFeeStructure.Fields.status, true));
			meFeeFilter.addKVR(KVR.eq(BaseEntity.Fields.deleted, false));

			return daoServiceInternal.find(Merchant_Fee_Structure.class.getSimpleName(), meFeeFilter);
		} catch (Exception e) {
			// TODO: handle exception
		}

		return null;

	}

	/**
	 * @param merchant
	 * @return
	 */
	public Merchant_Tech_Config checkMerchantTechConfig(Merchant merchant) {
		if (merchant == null) {
			return null;
		}
		try {
			DAOFilter mTechFilter = new DAOFilter(DAOFilterType.AND);
			mTechFilter.addKVR(KVR.eq(Merchant_Tech_Config.Fields.me_id, merchant.getId()));
			return daoServiceInternal.findOne(Merchant_Tech_Config.class.getSimpleName(), mTechFilter);

		} catch (Exception e) {

		}

		return null;
	}

	/**
	 * @param me_id
	 * @return
	 */
	public Merchant_Tech_Config findWebhookUrlByMerchantId(String me_id) {
		if (me_id == null) {
			return null;
		}
		try {
			DAOFilter mTechFilter = new DAOFilter(DAOFilterType.AND);
			mTechFilter.addKVR(KVR.eq(Merchant_Tech_Config.Fields.me_id, me_id));
			return daoServiceInternal.findOne(Merchant_Tech_Config.class.getSimpleName(), mTechFilter);

		} catch (Exception e) {

		}

		return null;
	}

	/**
	 * @param merchant
	 * @return
	 */
	public PaymentPage_Configuration getDefaultPaymentBoxDesign(Merchant merchant) {
		PaymentPage_Configuration paymentPage_Configuration = null;
		try {
			DAOFilter filter = new DAOFilter(DAOFilterType.AND, KVR.equalsKVR("ag_id", merchant.getAg_id()),
					KVR.equalsKVR("status", true));

			paymentPage_Configuration = daoServiceInternal.findOne(PaymentPage_Configuration.class.getSimpleName(),
					filter);

		} catch (Exception e) {

		}

		return paymentPage_Configuration;
	}

	/**
	 * @param merchant
	 * @return
	 */
	public PaymentPage_Configuration getPaymentBoxDesign(Merchant merchant) {
		PaymentPage_Configuration paymentPage_Configuration = null;
		try {
			DAOFilter filter = new DAOFilter(DAOFilterType.AND,
					KVR.equalsKVR(PaymentPage_Configuration.Fields.me_id, merchant.getId()),
					KVR.equalsKVR("status", true));

			paymentPage_Configuration = daoServiceInternal.findOne(PaymentPage_Configuration.class.getSimpleName(),
					filter);

		} catch (Exception e) {

		}

		return paymentPage_Configuration;
	}

	public Aggregator findAggregator(Merchant merchant) {
		try {
			DAOFilter filter = new DAOFilter(DAOFilterType.AND, KVR.eq(BaseEntity.Fields.id, merchant.getAg_id()));
			return daoServiceInternal.findOne(Aggregator.class.getSimpleName(), filter);
		} catch (Exception e) {
			// TODO: handle exception
		}

		return null;

	}

	public void updateTransactionStatus(String pg_ref, Transaction_Request transaction_Request, String status,
			String sub_status, Transaction_Status transaction_Status) {
		try {

			updateTransactionStatus(pg_ref, transaction_Request, status, sub_status, transaction_Status, null);

		} catch (Exception e) {
		}
	}

	public void updateTransactionStatus(String pg_ref, Transaction_Request transaction_Request, String status,
			String sub_status, Transaction_Status transaction_Status, String remarks) {
		try {

			updateTransactionStatus(pg_ref, transaction_Request, status, sub_status, transaction_Status, remarks, null);

		} catch (Exception e) {
		}
	}

	public void updateTransactionStatus(String pg_ref, Transaction_Request transaction_Request, String status,
			String sub_status, Transaction_Status transaction_Status, String remarks, String cust_ref) {
		try {

			transaction_Status.setStatus(status);
			transaction_Status.setSub_status(sub_status);
			transaction_Status.setAg_ref(transaction_Request.getAg_ref());
			transaction_Status.setMe_id(transaction_Request.getMe_id());
			transaction_Status.setAg_id(transaction_Request.getAg_id());
			transaction_Status.setMe_code(transaction_Request.getMe_code());
			transaction_Status.setAg_code(transaction_Request.getAg_code());
			transaction_Status.setPayment_instrument(transaction_Request.getPayment_instrument());
			transaction_Status.setOrder_no(transaction_Request.getOrder_no());
			transaction_Status.setPg_ref(pg_ref);
			transaction_Status.setCreation_date(transaction_Request.getCreation_date());

			if (remarks != null) {
				transaction_Status.setRemarks(remarks);
			}
			if (cust_ref != null) {
				transaction_Status.setCust_ref(cust_ref);
			}
			// SAVE TXN
			saveTxnStatusHistory(transaction_Status);
			daoServiceInternal.update(transaction_StatusService, transaction_Status.getId(), transaction_Status,
					getShortIdentifier(), PGConstants.CUD_BY);

		} catch (Exception e) {
			e.printStackTrace();
		}
	}

	/**
	 * @param ag_ref
	 * @return
	 */
	public Transaction_Status fetchTransactionStatus(String ag_ref) {

		Transaction_Status transaction_Status = null;

		try {

			DAOFilter tsFilter = new DAOFilter(DAOFilterType.AND, KVR.equalsKVR("ag_ref", ag_ref));
			transaction_Status = daoServiceInternal.findOne(Transaction_Status.class.getSimpleName(), tsFilter);

		} catch (Exception e) {
			logger.error("Exception in fetchTransactionStatus() ", e);
		}

		return transaction_Status;
	}

	public Merchant_Pg_Mcc getMerchantPgMcc(Transactions transactions) throws ClassNotFoundException {

		if (transactions == null) {
			return null;
		}
		DAOFilter filter = new DAOFilter(DAOFilterType.AND,
				KVR.equalsKVR(Merchant_Pg_Mcc.Fields.me_id, transactions.getMe_id()),
				KVR.equalsKVR(Merchant_Pg_Mcc.Fields.pg_id, transactions.getPg_id()), KVR.equalsKVR("status", true),
				KVR.equalsKVR("deleted", false));

		return daoServiceInternal.findOne(Merchant_Pg_Mcc.class.getSimpleName(), filter);

	}

	public void insertTransactionResponse(Transactions transactions, String tranResp, String respType)
			throws Exception {

		Transaction_PG_Response transactionPg = new Transaction_PG_Response();

		transactionPg.setAg_id(transactions.getAg_code());
		transactionPg.setAg_ref(transactions.getAg_ref());
		transactionPg.setPg_id(transactions.getPg_id());
		transactionPg.setResponse_type(respType);
		transactionPg.setMessage(tranResp);
		transactionPg.setCreation_date(DateUtils.getSimpleDateAndTime(new Date()));

		daoServiceInternal.create(transaction_PG_ResponseService, transactionPg, getShortIdentifier(),
				PGConstants.CUD_BY);

	}

	/**
	 * @param ag_ref
	 * @return
	 */
	public Transactions fetchTransactions(String ag_ref) {

		Transactions transactions = null;

		try {

			DAOFilter tsFilter = new DAOFilter(DAOFilterType.AND, KVR.equalsKVR("ag_ref", ag_ref));
			transactions = daoServiceInternal.findOne(Transactions.class.getSimpleName(), tsFilter);

		} catch (Exception e) {
			logger.error("Exception in fetchTransactionStatus() ", e);
		}

		return transactions;
	}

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
	 * @param pgId
	 * @return
	 */
	public List<Transaction_Status> getPendingTransaction(String pgId) {

		try {

			List<String> statusCode = List.of("05", "06", "07", "08");

			DAOFilter tsFilter = new DAOFilter();
			tsFilter.addKVR(KVR.in(Transaction_Status.Fields.sub_status, statusCode));
			tsFilter.addKVR(KVR.eq(Transaction_Status.Fields.status, "Pending"));
			tsFilter.addKVR(KVR.eq(Transaction_Status.Fields.pg_id, pgId));

			return daoServiceInternal.find(Transaction_Status.class.getSimpleName(), tsFilter);

		} catch (Exception e) {
			// TODO: handle exception
		}

		return null;

	}

	/**
	 * @param pgId
	 * @return
	 */
	public Transactions getTransactionsBypgId(String pgId) {
		try {

			DAOFilter tFilter = new DAOFilter();
			tFilter.addKVR(KVR.eq(Transactions.Fields.pg_id, pgId));
			return daoServiceInternal.findOne(Transactions.class.getSimpleName(), tFilter);

		} catch (Exception e) {
			// TODO: handle exception
		}
		return null;

	}

}
