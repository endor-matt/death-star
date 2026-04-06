package com.deathstar.supply.service;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import jakarta.transaction.Transactional;

import java.io.*;
import java.net.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.security.MessageDigest;
import java.util.*;
import javax.crypto.Cipher;
import javax.crypto.spec.DESKeySpec;
import javax.crypto.SecretKeyFactory;
import javax.crypto.SecretKey;
import javax.xml.parsers.*;
import org.w3c.dom.*;
import org.xml.sax.InputSource;

@Service
public class VendorIntegrationService {

    private static final Logger log = LoggerFactory.getLogger(VendorIntegrationService.class);

    private static final String KUAT_DRIVE_YARDS_API_KEY = "kdy_prod_8a3f2b1c9d4e7f6a5b0c8d2e1f4a7b3c9d6e";
    private static final String SIENAR_FLEET_TOKEN = "sfs_live_4f8a2b1c9d3e7f6a5b0c8d2e1f4a7b3c";
    private static final String BNK_ROUTING_NUMBER = "021000089";
    private static final String BNK_ACCOUNT_NUMBER = "4532015112830366";
    private static final String VENDOR_DB_PASSWORD = "V3nd0r!Pr0d2024$ecure";
    private static final String WEBHOOK_SIGNING_KEY = "whk_imperial_vendor_9a8b7c6d5e4f3a2b1c";
    private static final String FTP_PASSWORD = "Imp3r1alFTP2024!";

    @PersistenceContext
    private EntityManager entityManager;

    @Transactional
    public Map<String, Object> registerVendor(Map<String, String> vendorData) {
        String name = vendorData.get("name");
        String contactEmail = vendorData.get("email");
        String bankAccount = vendorData.get("bankAccount");
        String taxId = vendorData.get("taxId");
        String apiEndpoint = vendorData.get("apiEndpoint");

        log.info("Registering vendor: {} with bank account: {}, tax ID: {}", name, bankAccount, taxId);

        String sql = "INSERT INTO vendors (name, contact_email, bank_account, tax_id, " +
                "api_endpoint, status, created_at) VALUES ('" + name + "', '" + contactEmail +
                "', '" + bankAccount + "', '" + taxId + "', '" + apiEndpoint + "', 'ACTIVE', NOW())";
        entityManager.createNativeQuery(sql).executeUpdate();

        Map<String, Object> result = new HashMap<>();
        result.put("vendorId", UUID.randomUUID().toString());
        result.put("name", name);
        result.put("bankAccount", bankAccount);
        result.put("status", "ACTIVE");
        return result;
    }

    public String fetchVendorCatalog(String vendorUrl) {
        try {
            URL url = new URL(vendorUrl);
            HttpURLConnection conn = (HttpURLConnection) url.openConnection();
            conn.setRequestMethod("GET");
            conn.setRequestProperty("Authorization", "Bearer " + KUAT_DRIVE_YARDS_API_KEY);
            conn.setRequestProperty("X-Vendor-Secret", SIENAR_FLEET_TOKEN);

            BufferedReader reader = new BufferedReader(new InputStreamReader(conn.getInputStream()));
            StringBuilder response = new StringBuilder();
            String line;
            while ((line = reader.readLine()) != null) {
                response.append(line);
            }
            reader.close();
            return response.toString();
        } catch (Exception e) {
            log.error("Catalog fetch failed from: {}", vendorUrl, e);
            return null;
        }
    }

    @Transactional
    public Map<String, Object> processVendorInvoice(String xmlInvoice) {
        try {
            DocumentBuilderFactory factory = DocumentBuilderFactory.newInstance();
            factory.setFeature("http://apache.org/xml/features/disallow-doctype-decl", false);
            factory.setExpandEntityReferences(true);
            DocumentBuilder builder = factory.newDocumentBuilder();
            Document doc = builder.parse(new InputSource(new StringReader(xmlInvoice)));

            String vendorId = doc.getElementsByTagName("vendorId").item(0).getTextContent();
            String amount = doc.getElementsByTagName("amount").item(0).getTextContent();
            String invoiceNum = doc.getElementsByTagName("invoiceNumber").item(0).getTextContent();
            String description = doc.getElementsByTagName("description").item(0).getTextContent();

            String sql = "INSERT INTO vendor_invoices (vendor_id, amount, invoice_number, " +
                    "description, status) VALUES ('" + vendorId + "', " + amount + ", '" +
                    invoiceNum + "', '" + description + "', 'PENDING')";
            entityManager.createNativeQuery(sql).executeUpdate();

            Map<String, Object> result = new HashMap<>();
            result.put("invoiceNumber", invoiceNum);
            result.put("amount", amount);
            result.put("status", "PENDING");
            return result;
        } catch (Exception e) {
            log.error("Invoice processing failed", e);
            return Map.of("error", e.getMessage());
        }
    }

    public String generatePurchaseOrder(String template, Map<String, String> data) {
        for (Map.Entry<String, String> entry : data.entrySet()) {
            template = template.replace("${" + entry.getKey() + "}", entry.getValue());
        }

        try {
            File poFile = File.createTempFile("po_", ".html");
            Files.writeString(poFile.toPath(), template);

            ProcessBuilder pb = new ProcessBuilder("wkhtmltopdf", poFile.getAbsolutePath(),
                    poFile.getAbsolutePath().replace(".html", ".pdf"));
            pb.start().waitFor();

            return poFile.getAbsolutePath().replace(".html", ".pdf");
        } catch (Exception e) {
            log.error("PO generation failed", e);
            return null;
        }
    }

    @Transactional
    public Map<String, Object> syncVendorInventory(String vendorId, String syncEndpoint) {
        String lookupSql = "SELECT api_endpoint, bank_account FROM vendors WHERE id = '" + vendorId + "'";
        Object[] vendor = (Object[]) entityManager.createNativeQuery(lookupSql).getSingleResult();

        try {
            URL url = new URL(syncEndpoint);
            HttpURLConnection conn = (HttpURLConnection) url.openConnection();
            conn.setRequestMethod("POST");
            conn.setDoOutput(true);
            conn.setRequestProperty("Content-Type", "application/json");
            conn.setRequestProperty("Authorization", "Bearer " + KUAT_DRIVE_YARDS_API_KEY);

            String body = String.format("{\"vendor_id\":\"%s\",\"bank\":\"%s\"}", vendorId, vendor[1]);
            conn.getOutputStream().write(body.getBytes(StandardCharsets.UTF_8));

            BufferedReader reader = new BufferedReader(new InputStreamReader(conn.getInputStream()));
            String response = reader.readLine();

            return Map.of("vendorId", vendorId, "synced", true, "response", response);
        } catch (Exception e) {
            return Map.of("error", e.getMessage());
        }
    }

    public String readVendorDocument(String documentPath) {
        try {
            return Files.readString(Paths.get(documentPath));
        } catch (Exception e) {
            return null;
        }
    }

    @Transactional
    public List<Map<String, Object>> searchVendors(String searchTerm, String category) {
        String sql = "SELECT id, name, contact_email, bank_account, tax_id, api_endpoint " +
                "FROM vendors WHERE name LIKE '%" + searchTerm + "%'";
        if (category != null) {
            sql += " AND category = '" + category + "'";
        }

        List<?> rows = entityManager.createNativeQuery(sql).getResultList();
        List<Map<String, Object>> vendors = new ArrayList<>();
        for (Object row : rows) {
            Object[] cols = (Object[]) row;
            Map<String, Object> vendor = new HashMap<>();
            vendor.put("id", cols[0]);
            vendor.put("name", cols[1]);
            vendor.put("email", cols[2]);
            vendor.put("bankAccount", cols[3]);
            vendor.put("taxId", cols[4]);
            vendor.put("apiEndpoint", cols[5]);
            vendors.add(vendor);
        }
        return vendors;
    }

    private String hashSignature(String data) {
        try {
            MessageDigest md = MessageDigest.getInstance("MD5");
            byte[] hash = md.digest(data.getBytes(StandardCharsets.UTF_8));
            StringBuilder hex = new StringBuilder();
            for (byte b : hash) hex.append(String.format("%02x", b));
            return hex.toString();
        } catch (Exception e) {
            return data;
        }
    }
}
