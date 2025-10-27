package com.securepays.ag.core.Controller;

import javax.servlet.http.HttpServletRequest;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.CrossOrigin;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.securepays.ag.core.JWTUtils.IJWTInfo;
import com.securepays.ag.core.JWTUtils.IJWTResponse;
import com.securepays.ag.core.JWTUtils.JWTAuthService;
import com.securepays.ag.core.TxnUtils.CommonsUtils;
import com.securepays.ag.daoservice.DaoServiceInternal;
import com.securepays.ag.pgcommons.persistence.entity.Users;
import com.securepays.ag.pgcommons.spi.persistence.DAOFilter;
import com.securepays.ag.pgcommons.spi.persistence.DAOFilterType;
import com.securepays.ag.pgcommons.spi.persistence.KVR;

import io.jsonwebtoken.Claims;
import io.swagger.v3.oas.annotations.Operation;
@CrossOrigin(origins = "*")
@RestController
@RequestMapping("/api/auth")
public class AuthController {
	private static final Logger LOGGER = LoggerFactory.getLogger(AuthController.class);
	private final DaoServiceInternal daoServiceInternal;

	public AuthController(DaoServiceInternal daoServiceInternal) {
		this.daoServiceInternal = daoServiceInternal;
	}

	@Operation(summary = "Generate JWT token", description = "Public API - does not require authentication")
	@PostMapping("/generatetoken")
	public ResponseEntity<?> generateJWTToken(@RequestBody IJWTInfo iJwtInfo, HttpServletRequest request) {

		try {
			String ip = CommonsUtils.getRequestIp(request);
			String userAgent = CommonsUtils.getRequestUserAgent(request);
			LOGGER.info("Client IP Address: " + (ip != null ? ip : "Unknown"));
			LOGGER.info("User-Agent: " + (userAgent != null ? userAgent : "Unknown"));

		} catch (Exception e) {

		}
		try {

			if (iJwtInfo.getUser_id() == null || iJwtInfo.getUser_id().isBlank()) {
				return ResponseEntity.badRequest().body("User ID is required");
			}
			DAOFilter userFilter = new DAOFilter(DAOFilterType.AND);
			userFilter.addKVR(KVR.eq(Users.Fields.mobile_no, iJwtInfo.getUser_id()));
			userFilter.addKVR(KVR.eq(Users.Fields.status, "A"));

			Users user = daoServiceInternal.findOne(Users.class.getSimpleName(), userFilter);
			if (user == null) {
				return ResponseEntity.badRequest().body("User not Found");
			}

			// Generate JWT
			String token = JWTAuthService.generateToken(iJwtInfo);

			IJWTResponse response = new IJWTResponse();
			response.setUser_id(iJwtInfo.getUser_id());
			response.setToken(token);

			return ResponseEntity.ok(response);

		} catch (IllegalArgumentException e) {
			return ResponseEntity.badRequest().body("Invalid input: " + e.getMessage());
		} catch (Exception e) {
			return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR)
					.body("An error occurred while generating the token.");
		}
	}

	@PostMapping("/validateToken")
	public ResponseEntity<?> validateToken(@RequestBody String token) {

		Claims value = JWTAuthService.decodeAndVerifyToken(token);
		return ResponseEntity.ok(value.getSubject());

	}

}
