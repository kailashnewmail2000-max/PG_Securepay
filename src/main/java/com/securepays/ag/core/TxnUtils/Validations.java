package com.securepays.ag.core.TxnUtils;

import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;

import org.springframework.stereotype.Component;

import com.securepays.ag.core.Bean.TransactionRequestBean;
import com.securepays.ag.core.JWTUtils.JWTAuthService;
import com.securepays.ag.daoservice.DaoServiceInternal;
import com.securepays.ag.pgcommons.bean.MerchantIPBean;
import com.securepays.ag.pgcommons.persistence.entity.Merchant;
import com.securepays.ag.pgcommons.persistence.entity.Transaction_Request;
import com.securepays.ag.pgcommons.persistence.entity.Users;
import com.securepays.ag.pgcommons.spi.persistence.BaseEntity;
import com.securepays.ag.pgcommons.spi.persistence.DAOFilter;
import com.securepays.ag.pgcommons.spi.persistence.DAOFilterType;
import com.securepays.ag.pgcommons.spi.persistence.KVR;

import io.jsonwebtoken.Claims;

/**
 * @author Avinash Kushwaha
 */
@Component
public class Validations {

	private final DaoServiceInternal daoServiceInternal;

	public Validations(DaoServiceInternal daoServiceInternal) {
		this.daoServiceInternal = daoServiceInternal;
	}

	/**
	 * @param auth
	 * @param ip
	 * @param domain
	 * @param channel
	 * @param fingerprint
	 * @param token
	 * @return
	 */
	public static List<String> validateHeaders(String auth, String ip, String domain, String channel,
			String fingerprint, String token) {
		List<String> missingHeaders = new ArrayList<>();

		if (isBlank(auth))
			missingHeaders.add("Authorization");
		if (isBlank(ip))
			missingHeaders.add("X-IP");
		if (isBlank(domain))
			missingHeaders.add("X-domain");
		if (isBlank(channel))
			missingHeaders.add("X-channel");
		if (isBlank(fingerprint))
			missingHeaders.add("X-Browser-Fingerprint");
		if (isBlank(token))
			missingHeaders.add("X-token");

		return missingHeaders;
	}

	/**
	 * @param value
	 * @return
	 */
	private static boolean isBlank(String value) {
		return value == null || value.trim().isEmpty();
	}

	/**
	 * @param ip
	 * @param domain
	 * @param merchant
	 * @return
	 */
	public static boolean checkIpAndDomain(String ip, String domain, Merchant merchant) {
		if (ip == null || ip.trim().isEmpty() || merchant == null) {
			return false;
		}
		try {
			List<MerchantIPBean> ipList = merchant.getMerchantIP();
			if (ipList != null) {
				for (MerchantIPBean bean : ipList) {
					if (bean != null && ip.equals(bean.getMerchantIP()) && Boolean.TRUE.equals(bean.getStatus())) {
						return true;
					}
				}
			}

		} catch (Exception e) {

		}
		return false;

	}

	/**
	 * @param paymentRequest
	 * @param token
	 * @return
	 */
	public static boolean checkSumValidate(TransactionRequestBean paymentRequest, String token) {
		if (paymentRequest == null) {
			return false;
		}

		if (token == null || token.trim().isEmpty()) {
			return false;
		}
		try {
			String checkSum = paymentRequest.getOrderNumber() + ":" + paymentRequest.getAmount();
			if (generateSHA512Hash(checkSum).equals(token)) {
				return true;
			}
		} catch (Exception e) {
			// TODO: handle exception
		}
		return false;
	}

	/**
	 * @param input
	 * @return
	 */
	public static String generateSHA512Hash(String input) {
		try {
			MessageDigest digest = MessageDigest.getInstance("SHA-512");

			byte[] hashedBytes = digest.digest(input.getBytes());

			StringBuilder hexString = new StringBuilder();
			for (byte b : hashedBytes) {
				hexString.append(String.format("%02x", b));
			}

			return hexString.toString();
		} catch (NoSuchAlgorithmException e) {
			e.printStackTrace();
			return null;
		}
	}

	/**
	 * @param authorization
	 * @param ip
	 * @return
	 */
	public static List<String> validateHeadersForStatus(String authorization, String ip) {

		List<String> missingHeaders = new ArrayList<>();

		if (isBlank(authorization))
			missingHeaders.add("Authorization");
		if (isBlank(ip))
			missingHeaders.add("X-IP");

		return missingHeaders;
	}

	/**
	 * @param token
	 * @return
	 */
	public Users checkUsersByToken(String token) {
		try {
			Claims value = JWTAuthService.decodeAndVerifyToken(token);

			if (value != null && value.getSubject() != null && !value.getSubject().trim().isEmpty()) {
				Date currentTime = new Date();
				Date time = value.getExpiration();
				if (time.before(currentTime)) {
					return null;
				}

				String userId = value.getSubject();
				DAOFilter userFilter = new DAOFilter(DAOFilterType.AND);
				userFilter.addKVR(KVR.eq(Users.Fields.mobile_no, userId));
				userFilter.addKVR(KVR.eq(Users.Fields.status, "A"));

				return daoServiceInternal.findOne(Users.class.getSimpleName(), userFilter);

			} else {
				return null;

			}

		} catch (Exception e) {
			// TODO: handle exception
			e.printStackTrace();
		}
		return null;

	}

	/**
	 * @param users
	 * @return
	 */
	public Merchant checkMerchant(Users users) {
		try {
			if (users != null) {
				DAOFilter merchantFilter = new DAOFilter(DAOFilterType.AND);
				merchantFilter.addKVR(KVR.eq(BaseEntity.Fields.id, users.getMe_id()));
				merchantFilter.addKVR(KVR.eq(Merchant.Fields.status, true));
				merchantFilter.addKVR(KVR.eq(Merchant.Fields.auth_status, true));

				return daoServiceInternal.findOne(Merchant.class.getSimpleName(), merchantFilter);
			}

		} catch (Exception e) {
			// TODO: handle exception
			e.printStackTrace();
		}
		return null;

	}

	/**
	 * @param orderNumber
	 * @param me_id
	 * @return
	 */
	public Transaction_Request checkDuplicateOrderNumber(String orderNumber, String me_id) {
		if (orderNumber == null && me_id == null) {
			return null;
		}

		try {
			DAOFilter trFilter = new DAOFilter(DAOFilterType.AND);
			trFilter.addKVR(KVR.eq(Transaction_Request.Fields.me_id, me_id));
			trFilter.addKVR(KVR.eq(Transaction_Request.Fields.order_no, orderNumber));

			Transaction_Request transactionRequest = daoServiceInternal
					.findOne(Transaction_Request.class.getSimpleName(), trFilter);
			return transactionRequest;
		} catch (Exception e) {
			// TODO: handle exception
		}

		return null;
	}

	

}
