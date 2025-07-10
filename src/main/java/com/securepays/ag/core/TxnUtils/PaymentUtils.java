package com.securepays.ag.core.TxnUtils;

import com.securepays.ag.core.Bean.TransactionRequestBean;
import com.securepays.ag.daoservice.DaoServiceInternal;
import com.securepays.ag.pgcommons.persistence.entity.*;
import com.securepays.ag.pgcommons.spi.persistence.DAOFilter;
import com.securepays.ag.pgcommons.spi.persistence.DAOFilterType;
import com.securepays.ag.pgcommons.spi.persistence.KVR;
import org.springframework.context.ApplicationContext;
import org.springframework.stereotype.Component;

import java.lang.invoke.MethodHandles;
import java.lang.reflect.Method;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.logging.Level;
import java.util.logging.Logger;

@Component
public class PaymentUtils {
	private static final Logger LOGGER = Logger.getLogger(MethodHandles.lookup().lookupClass().getName());
	private static final Map<String, Method> METHOD_CACHE = new ConcurrentHashMap<>();
	private static final String BASE_PACKAGE = "com.securepays.ag.core.BankUtils";

	private final DaoServiceInternal daoServiceInternal;
	private final ApplicationContext context;

	public PaymentUtils(DaoServiceInternal daoServiceInternal, ApplicationContext context) {
		this.daoServiceInternal = daoServiceInternal;
		this.context = context;
	}

	/**
	 * @param txnRequest
	 * @param transactions
	 * @param transactionStatus
	 * @param paymentGateway
	 * @return
	 */
	public String processPayments(Transaction_Request txnRequest, Transactions transactions,
			Transaction_Status transactionStatus, Payment_Gateway paymentGateway) {
		return invokeBankMethod(txnRequest, transactions, transactionStatus, paymentGateway);
	}

	/**
	 * @param txnRequest
	 * @param transactions
	 * @param transactionStatus
	 * @param paymentGateway
	 * @param paymentRequest
	 * @return
	 */
	public String processPaymentCard(Transaction_Request txnRequest, Transactions transactions,
			Transaction_Status transactionStatus, Payment_Gateway paymentGateway,
			TransactionRequestBean paymentRequest) {
		return invokeBankMethod(txnRequest, transactions, transactionStatus, paymentGateway);
	}

	/**
	 * @param txnRequest
	 * @param transactions
	 * @param transactionStatus
	 * @param paymentGateway
	 * @return
	 */
	private String invokeBankMethod(Transaction_Request txnRequest, Transactions transactions,
			Transaction_Status transactionStatus, Payment_Gateway paymentGateway) {
		try {
			PG_Router pgRouter = getRouter(paymentGateway);
			if (pgRouter == null) {
				LOGGER.warning(() -> "Router not found for gateway: %s".formatted(paymentGateway.getName()));
				return "Router not found for gateway: %s".formatted(paymentGateway.getName());
			}

			String className = "%s.%s".formatted(BASE_PACKAGE, pgRouter.getClassName());
			String methodName = pgRouter.getMethodName();

			Method method = getMethod(className, methodName);
			Object instance = context.getBean(Class.forName(className));

			Object response = method.invoke(instance, txnRequest, transactions, transactionStatus, paymentGateway);
			return response != null ? response.toString() : "No response from bank";

		} catch (ReflectiveOperationException e) {
			LOGGER.log(Level.SEVERE, "Error processing payment", e);
			return "An internal error occurred while processing the payment.";
		}
	}

	/**
	 * @param className
	 * @param methodName
	 * @return
	 * @throws ReflectiveOperationException
	 */
	private Method getMethod(String className, String methodName) throws ReflectiveOperationException {
		String cacheKey = "%s-%s".formatted(className, methodName);

		return METHOD_CACHE.computeIfAbsent(cacheKey, key -> {
			try {
				Class<?> clazz = Class.forName(className);
				return clazz.getMethod(methodName, Transaction_Request.class, Transactions.class,
						Transaction_Status.class, Payment_Gateway.class);
			} catch (ReflectiveOperationException e) {
				LOGGER.log(Level.SEVERE, "Failed to load method: %s".formatted(key), e);
				throw new RuntimeException("Failed to load method %s".formatted(key), e);
			}
		});
	}

	/**
	 * @param paymentGateway
	 * @return
	 */
	private PG_Router getRouter(Payment_Gateway paymentGateway) {
		try {
			String pgName = paymentGateway.getName().replaceAll("\\s+", "").toUpperCase();
			DAOFilter filter = new DAOFilter(DAOFilterType.AND);

			if (paymentGateway.getPg_provider_id() != null) {
				filter.addKVR(KVR.eq(PG_Router.Fields.pg_provider_id, paymentGateway.getPg_provider_id()));
			} else {
				filter.addKVR(KVR.eq(PG_Router.Fields.identifier_1, pgName));
			}

			return daoServiceInternal.findOne(PG_Router.class.getSimpleName(), filter);
		} catch (Exception e) {
			LOGGER.log(Level.WARNING, "Error fetching router", e);
			return null;
		}
	}
}