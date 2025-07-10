package com.securepays.ag.core.JWTUtils;

import java.security.Key;
import java.util.Base64;
import java.util.Date;

import javax.annotation.PostConstruct;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import com.securepays.ag.core.Controller.CreateOrderController;

import io.jsonwebtoken.Claims;
import io.jsonwebtoken.JwtException;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.SignatureAlgorithm;
import io.jsonwebtoken.io.Encoders;
import io.jsonwebtoken.security.Keys;

@Service
public class JWTAuthService {

    private static final Logger logger = LoggerFactory.getLogger(CreateOrderController.class);

    private static String base64Secret = "A0/4Xh6ONBiw8irTqVxPf3QNDq296kw2/9tQVoiIwjt3+Chz3NveJsP965fb+cOm1VggIVial9Inj9AYq393Lg==";


    private static long expiry = 1200000 ;

    private static Key signingKey;

    // Generate a JWT token
    public static String generateToken(IJWTInfo jwtInfo) {
        Claims claims = Jwts.claims().setSubject(jwtInfo.getUser_id());
        Date now = new Date();
        Date expiryDate = new Date(now.getTime() + expiry);

        return Jwts.builder().setClaims(claims).setIssuedAt(now).setExpiration(expiryDate)
                .signWith(signingKey, SignatureAlgorithm.HS512).compact();
    }

    // Decode and validate a JWT token
    public static Claims decodeAndVerifyToken(String token) {
        try {
            return Jwts.parserBuilder().setSigningKey(signingKey).build().parseClaimsJws(token).getBody();
        } catch (JwtException e) {
            logger.error("Invalid JWT: " + e.getMessage());
            return null;
        }
    }

    // Utility method to generate a new secure secret (run once, not used in prod)
    public static void main(String[] args) {
        Key key = Keys.secretKeyFor(SignatureAlgorithm.HS512);
        String base64Key = Encoders.BASE64.encode(key.getEncoded());
        System.out.println("Generated JWT_SECRET (Base64): " + base64Key);
    }

    @PostConstruct
    public void init() {
        if (base64Secret == null || base64Secret.isBlank()) {
            throw new IllegalArgumentException("JWT secret must be configured!");
        }
        byte[] decodedKey = Base64.getDecoder().decode(base64Secret);
        signingKey = Keys.hmacShaKeyFor(decodedKey);
    }
}
