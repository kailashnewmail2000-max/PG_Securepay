package com.securepays.ag.core.TxnUtils;

import org.springframework.stereotype.Component;

import com.securepays.ag.core.Bean.TransactionResponseBean;
import com.securepays.ag.daoservice.DaoServiceInternal;
import com.securepays.ag.pgcommons.persistence.entity.Merchant;
import com.securepays.ag.pgcommons.persistence.entity.Response_Code_Master;
import com.securepays.ag.pgcommons.persistence.entity.Transaction_Request;
import com.securepays.ag.pgcommons.persistence.entity.Transaction_Status;
import com.securepays.ag.pgcommons.spi.persistence.DAOFilter;
import com.securepays.ag.pgcommons.spi.persistence.DAOFilterType;
import com.securepays.ag.pgcommons.spi.persistence.KVR;

@Component
public class OtherAPIsUtils {

	private final DaoServiceInternal daoServiceInternal;
	private final MongoDbUtils mongoDbUtils;

	OtherAPIsUtils(DaoServiceInternal daoServiceInternal, MongoDbUtils mongoDbUtils) {
		this.daoServiceInternal = daoServiceInternal;
		this.mongoDbUtils = mongoDbUtils;
	}

	/**
	 * @param transactionRequest
	 * @param responseCode
	 * @return
	 */
	public TransactionResponseBean commonConfigurationResponse(Transaction_Request transactionRequest,
			String responseCode) {

		try {
			Merchant merchant = daoServiceInternal.findById(Merchant.class.getSimpleName(),
					transactionRequest.getMe_id());

			if (merchant != null) {

				Transaction_Status transactionStatus = mongoDbUtils.getTransactionStatus(transactionRequest.getMe_id(),
						transactionRequest.getAg_ref());
				if (transactionStatus != null) {

					return prepareTxnResponse(transactionRequest, transactionStatus, merchant, responseCode);
				}

			}

		} catch (Exception e) {
			// TODO: handle exception
			e.printStackTrace();
		}

		return null;

	}

	/**
	 * @param transactionRequest
	 * @param transactionStatus
	 * @param merchant
	 * @param responseCode
	 * @return
	 */
	private TransactionResponseBean prepareTxnResponse(Transaction_Request transactionRequest,
			Transaction_Status transactionStatus, Merchant merchant, String responseCode) {

		try {

			TransactionResponseBean TransactionResponseBean = new TransactionResponseBean();
			TransactionResponseBean.setAmount(transactionRequest.getAmount());
			TransactionResponseBean.setOrderNumber(transactionRequest.getOrder_no());
			TransactionResponseBean.setTransactionReference(transactionRequest.getAg_ref());
			TransactionResponseBean.setTransactionDateTime(transactionRequest.getCreation_date_str());
			TransactionResponseBean.setCountryCode(transactionRequest.getCountry_code());
			TransactionResponseBean.setCurrencyCode(transactionRequest.getCurrency_code());
			TransactionResponseBean.setPaymode(transactionRequest.getPaymode_id());
			TransactionResponseBean.setBankReference(transactionStatus.getPg_ref());
			TransactionResponseBean.setTransactionStatus(transactionStatus.getStatus());
			TransactionResponseBean.setUtrNumber(transactionStatus.getCust_ref());
			TransactionResponseBean.setCustomerName(transactionRequest.getCust_name());
			TransactionResponseBean.setMobileNumber(transactionRequest.getMobile_no());
			TransactionResponseBean.setEmailId(transactionRequest.getEmail_id());
			if (responseCode != null) {
				DAOFilter responseFilter = new DAOFilter(DAOFilterType.AND,
						KVR.eq(Response_Code_Master.Fields.response_code, responseCode));

				Response_Code_Master responsecodeMaset = daoServiceInternal
						.findOne(Response_Code_Master.class.getSimpleName(), responseFilter);
				if (responsecodeMaset != null) {
					TransactionResponseBean.setResponseMessage(responsecodeMaset.getMessage());
					TransactionResponseBean.setResponseCode(responseCode);
				}

			}

			return TransactionResponseBean;
		} catch (Exception e) {
			// TODO: handle exception
		}

		return null;
	}

}
