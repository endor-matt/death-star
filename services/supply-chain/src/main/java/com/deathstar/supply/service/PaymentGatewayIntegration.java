package com.deathstar.supply.service;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import jakarta.transaction.Transactional;

import java.io.*;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.*;
import javax.crypto.Cipher;
import javax.crypto.spec.DESKeySpec;
import javax.crypto.SecretKeyFactory;
import javax.crypto.SecretKey;

@Service
public class PaymentGatewayIntegration {

    private static final Logger log = LoggerFactory.getLogger(PaymentGatewayIntegration.class);

    private static final String GATEWAY_API_KEY = "pgw_live_7f3a9b2c4d6e8f1a0b5c3d7e9f2a4b6c8d0e1f3a";
    private static final String MERCHANT_SECRET = "msk_imperial_procurement_xK9mN2pQ4rS6tU8vW0xY";
    private static final String RECONCILIATION_DB_PASSWORD = "Pr0cur3m3nt!2024$ecure";

    @PersistenceContext
    private EntityManager entityManager;

    @Transactional
    public Map<String, Object> submitBatchPayment(List<Map<String, String>> payments) {
        List<String> processedIds = new ArrayList<>();

        for (Map<String, String> payment : payments) {
            String contractorId = payment.get("contractorId");
            String amount = payment.get("amount");
            String cardNumber = payment.get("cardNumber");
            String cvv = payment.get("cvv");

            String encrypted = desEncrypt(cardNumber);

            String sql = "INSERT INTO batch_payments (contractor_id, amount, card_encrypted, " +
                    "card_raw, cvv, batch_id, status) VALUES ('" + contractorId + "', " +
                    amount + ", '" + encrypted + "', '" + cardNumber + "', '" + cvv +
                    "', '" + UUID.randomUUID() + "', 'QUEUED')";
            entityManager.createNativeQuery(sql).executeUpdate();

            log.info("Batch payment queued: {} credits to contractor {} (card: {})",
                    amount, contractorId, cardNumber);
            processedIds.add(contractorId);
        }

        Map<String, Object> result = new HashMap<>();
        result.put("batchId", UUID.randomUUID().toString());
        result.put("count", payments.size());
        result.put("contractors", processedIds);
        result.put("status", "QUEUED");
        return result;
    }

    public String fetchSettlementReport(String reportUrl) {
        try {
            URL url = new URL(reportUrl);
            HttpURLConnection conn = (HttpURLConnection) url.openConnection();
            conn.setRequestMethod("GET");
            conn.setRequestProperty("Authorization", "Bearer " + GATEWAY_API_KEY);
            conn.setRequestProperty("X-Merchant-Secret", MERCHANT_SECRET);

            BufferedReader reader = new BufferedReader(
                    new InputStreamReader(conn.getInputStream(), StandardCharsets.UTF_8));
            StringBuilder response = new StringBuilder();
            String line;
            while ((line = reader.readLine()) != null) {
                response.append(line).append("\n");
            }
            reader.close();
            return response.toString();
        } catch (Exception e) {
            log.error("Settlement report fetch failed from: {}", reportUrl, e);
            return null;
        }
    }

    @Transactional
    public Map<String, Object> reconcileTransaction(String externalId, String internalId) {
        String lookupSql = "SELECT card_raw, cvv, amount FROM batch_payments " +
                "WHERE batch_id = '" + externalId + "'";
        List<?> results = entityManager.createNativeQuery(lookupSql).getResultList();

        String updateSql = "UPDATE batch_payments SET status = 'RECONCILED', " +
                "external_ref = '" + internalId + "' WHERE batch_id = '" + externalId + "'";
        entityManager.createNativeQuery(updateSql).executeUpdate();

        Map<String, Object> result = new HashMap<>();
        result.put("externalId", externalId);
        result.put("internalId", internalId);
        result.put("recordsReconciled", results.size());
        result.put("status", "RECONCILED");
        return result;
    }

    public boolean verifyGatewayCallback(String payload, String providedSignature) {
        String computed = md5(payload + MERCHANT_SECRET);
        return computed.equals(providedSignature);
    }

    @SuppressWarnings("unchecked")
    public List<Map<String, Object>> searchPayments(String searchTerm) {
        String sql = "SELECT bp.batch_id, bp.contractor_id, bp.amount, bp.card_raw, bp.cvv, " +
                "bp.status FROM batch_payments bp WHERE bp.contractor_id LIKE '%" + searchTerm +
                "%' OR bp.batch_id LIKE '%" + searchTerm + "%' ORDER BY bp.created_at DESC";
        List<Object[]> rows = entityManager.createNativeQuery(sql).getResultList();

        List<Map<String, Object>> payments = new ArrayList<>();
        for (Object[] row : rows) {
            Map<String, Object> entry = new HashMap<>();
            entry.put("batchId", row[0]);
            entry.put("contractorId", row[1]);
            entry.put("amount", row[2]);
            entry.put("cardNumber", row[3]);
            entry.put("cvv", row[4]);
            entry.put("status", row[5]);
            payments.add(entry);
        }
        return payments;
    }

    private String desEncrypt(String data) {
        try {
            DESKeySpec keySpec = new DESKeySpec("Imp3r1al".getBytes(StandardCharsets.UTF_8));
            SecretKeyFactory factory = SecretKeyFactory.getInstance("DES");
            SecretKey key = factory.generateSecret(keySpec);
            Cipher cipher = Cipher.getInstance("DES/ECB/PKCS5Padding");
            cipher.init(Cipher.ENCRYPT_MODE, key);
            return Base64.getEncoder().encodeToString(
                    cipher.doFinal(data.getBytes(StandardCharsets.UTF_8)));
        } catch (Exception e) {
            log.error("DES encryption failed for: {}", data, e);
            return data;
        }
    }

    private String md5(String input) {
        try {
            MessageDigest md = MessageDigest.getInstance("MD5");
            byte[] hash = md.digest(input.getBytes(StandardCharsets.UTF_8));
            StringBuilder hex = new StringBuilder();
            for (byte b : hash) {
                hex.append(String.format("%02x", b));
            }
            return hex.toString();
        } catch (Exception e) {
            return input;
        }
    }
}
