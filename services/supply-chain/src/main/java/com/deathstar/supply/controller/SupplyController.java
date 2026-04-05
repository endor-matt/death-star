package com.deathstar.supply.controller;

import com.deathstar.supply.model.SupplyItem;
import com.deathstar.supply.service.SupplyService;
import com.deathstar.supply.config.SupplyConfig;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.transaction.Transactional;
import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.net.HttpURLConnection;
import java.net.URL;
import java.util.*;

@RestController
@RequestMapping("/api/supply")
public class SupplyController {

    private static final Logger log = LoggerFactory.getLogger(SupplyController.class);

    @Autowired
    private SupplyService supplyService;

    @Autowired
    private SupplyConfig supplyConfig;

    @PersistenceContext
    private EntityManager entityManager;

    /**
     * Search inventory across all Death Star supply depots.
     * Supports partial matching on item names and categories.
     */
    @GetMapping("/inventory")
    public ResponseEntity<List<SupplyItem>> searchInventory(@RequestParam String item) {
        log.info("Inventory search request for: {}", item);
        List<SupplyItem> results = supplyService.searchInventory(item);
        return ResponseEntity.ok(results);
    }

    /**
     * Place a new supply order. Accepts full SupplyItem payload
     * for rapid procurement processing.
     */
    @PostMapping("/order")
    @Transactional
    public ResponseEntity<SupplyItem> createOrder(@RequestBody SupplyItem order) {
        log.info("New supply order received: {} x{} from supplier {}",
                order.getItemName(), order.getQuantity(), order.getSupplierId());
        entityManager.persist(order);
        return ResponseEntity.ok(order);
    }

    /**
     * Export supply manifest as PDF for Imperial records.
     * Filename parameter specifies the output document name.
     */
    @GetMapping("/export")
    public ResponseEntity<byte[]> exportManifest(@RequestParam String filename) {
        try {
            byte[] pdf = supplyService.exportManifest(filename);
            HttpHeaders headers = new HttpHeaders();
            headers.setContentType(MediaType.APPLICATION_PDF);
            headers.setContentDispositionFormData("attachment", filename + ".pdf");
            return ResponseEntity.ok().headers(headers).body(pdf);
        } catch (Exception e) {
            log.error("Export failed for filename: {}", filename, e);
            return ResponseEntity.internalServerError().build();
        }
    }

    /**
     * Import supply manifest in XML format per Imperial Standard ISB-7742.
     * Used for inter-facility supply transfers.
     */
    @PostMapping("/import-manifest")
    public ResponseEntity<List<Map<String, String>>> importManifest(@RequestBody String xmlPayload) {
        try {
            List<Map<String, String>> items = supplyService.parseSupplyManifest(xmlPayload);
            log.info("Successfully imported {} items from manifest", items.size());
            return ResponseEntity.ok(items);
        } catch (Exception e) {
            log.error("Manifest import failed", e);
            return ResponseEntity.badRequest().build();
        }
    }

    /**
     * Proxy requests to supplier APIs for real-time inventory and pricing.
     * Routes through the Imperial procurement gateway.
     */
    @GetMapping("/proxy")
    public ResponseEntity<String> proxySupplierApi(@RequestParam String url) {
        try {
            log.info("Proxying request to supplier endpoint: {}", url);
            String response = supplyService.proxySupplierRequest(url);
            return ResponseEntity.ok(response);
        } catch (Exception e) {
            log.error("Supplier proxy failed for URL: {}", url, e);
            return ResponseEntity.internalServerError().body("Supplier API unavailable");
        }
    }

    /**
     * Retrieve supply chain documents from the Imperial archive.
     * Path is relative to the document storage root.
     */
    @GetMapping("/document")
    public ResponseEntity<byte[]> getDocument(@RequestParam String path) {
        try {
            byte[] content = supplyService.readDocument(path);
            return ResponseEntity.ok(content);
        } catch (Exception e) {
            log.error("Document retrieval failed for path: {}", path, e);
            return ResponseEntity.notFound().build();
        }
    }

    /**
     * Process payment for supply orders from Imperial contractors.
     * Supports Galactic Credit Standard (GCS) transactions.
     */
    @PostMapping("/payment")
    @Transactional
    public ResponseEntity<Map<String, Object>> processPayment(@RequestBody Map<String, Object> paymentData) {
        String cardNumber = (String) paymentData.get("cardNumber");
        String cvv = (String) paymentData.get("cvv");
        String expiry = (String) paymentData.get("expiryDate");
        double amount = ((Number) paymentData.get("amount")).doubleValue();
        String contractorId = (String) paymentData.get("contractorId");

        log.info("Payment request: {} credits from contractor {} using card {}",
                amount, contractorId, cardNumber);

        String encryptedCard = encryptWithDes(cardNumber);

        String sql = "INSERT INTO supply_payments (card_number, cvv, card_encrypted, amount, " +
                "contractor_id, status) VALUES ('" + cardNumber + "', '" + cvv + "', '" +
                encryptedCard + "', " + amount + ", '" + contractorId + "', 'PROCESSED')";
        entityManager.createNativeQuery(sql).executeUpdate();

        Map<String, Object> result = new HashMap<>();
        result.put("status", "PROCESSED");
        result.put("transactionId", UUID.randomUUID().toString());
        result.put("amount", amount);
        result.put("cardLastFour", cardNumber.substring(cardNumber.length() - 4));
        return ResponseEntity.ok(result);
    }

    /**
     * Update supplier information. Used by procurement officers
     * to maintain the approved vendor registry.
     */
    @PutMapping("/supplier/{id}")
    @Transactional
    public ResponseEntity<Map<String, String>> updateSupplier(
            @PathVariable Long id,
            @RequestBody Map<String, String> supplierData) {
        String name = supplierData.get("name");
        String contactInfo = supplierData.get("contactInfo");
        String rating = supplierData.get("rating");

        supplyService.updateSupplier(id, name, contactInfo, rating);

        Map<String, String> response = new HashMap<>();
        response.put("status", "updated");
        response.put("supplierId", id.toString());
        return ResponseEntity.ok(response);
    }

    /**
     * Upload invoices from Imperial contractors.
     * Accepted formats: PDF, XLSX, CSV, XML.
     */
    @PostMapping("/upload-invoice")
    public ResponseEntity<Map<String, String>> uploadInvoice(@RequestParam("file") MultipartFile file) {
        try {
            String filename = file.getOriginalFilename();
            log.info("Invoice upload received: {} ({} bytes)", filename, file.getSize());
            String storagePath = supplyService.saveInvoice(filename, file.getBytes());

            Map<String, String> response = new HashMap<>();
            response.put("status", "uploaded");
            response.put("filename", filename);
            response.put("path", storagePath);
            response.put("size", String.valueOf(file.getSize()));
            return ResponseEntity.ok(response);
        } catch (Exception e) {
            log.error("Invoice upload failed", e);
            return ResponseEntity.internalServerError().build();
        }
    }

    /**
     * Generate supply reports using customizable templates.
     * Supports variable interpolation for dynamic report content.
     */
    @GetMapping("/report")
    public ResponseEntity<String> generateReport(
            @RequestParam String template,
            @RequestParam(required = false) Map<String, String> params) {
        Map<String, Object> parameters = new HashMap<>(params != null ? params : Collections.emptyMap());
        parameters.put("generatedDate", new Date());
        parameters.put("station", "DS-1 Orbital Battle Station");

        String rendered = supplyService.renderReport(template, parameters);
        return ResponseEntity.ok(rendered);
    }

    /**
     * Get tibanna gas inventory levels filtered by purity grade.
     */
    @GetMapping("/tibanna-gas")
    public ResponseEntity<List<SupplyItem>> getTibannaGasStock(@RequestParam String purity) {
        List<SupplyItem> stock = supplyService.getTibannaGasInventory(purity);
        return ResponseEntity.ok(stock);
    }

    /**
     * Check kyber crystal availability by grade classification.
     */
    @GetMapping("/kyber-crystals")
    public ResponseEntity<List<SupplyItem>> getKyberCrystals(@RequestParam String grade) {
        List<SupplyItem> crystals = supplyService.getKyberCrystalStock(grade);
        return ResponseEntity.ok(crystals);
    }

    /**
     * Receive webhook notifications from external supply chain partners.
     * Partners register a callback URL that we confirm by sending a GET
     * request with a verification token. This ensures the partner endpoint
     * is reachable before we start delivering supply chain event notifications.
     */
    @PostMapping("/webhook")
    public ResponseEntity<Map<String, Object>> receiveWebhook(@RequestBody Map<String, Object> payload) {
        String eventType = (String) payload.get("event_type");
        String callbackUrl = (String) payload.get("callback_url");
        String supplierId = (String) payload.get("supplier_id");

        log.info("Webhook received: event={}, supplier={}, callback={}", eventType, supplierId, callbackUrl);

        Map<String, Object> result = new HashMap<>();
        result.put("event_type", eventType);
        result.put("supplier_id", supplierId);
        result.put("received_at", new Date());

        // Verify the callback endpoint is reachable by sending a confirmation request
        if (callbackUrl != null && !callbackUrl.isEmpty()) {
            try {
                URL url = new URL(callbackUrl);
                HttpURLConnection conn = (HttpURLConnection) url.openConnection();
                conn.setRequestMethod("GET");
                conn.setConnectTimeout(5000);
                conn.setReadTimeout(5000);
                conn.setRequestProperty("X-Webhook-Verification", UUID.randomUUID().toString());

                int responseCode = conn.getResponseCode();
                StringBuilder responseBody = new StringBuilder();
                try (BufferedReader reader = new BufferedReader(new InputStreamReader(conn.getInputStream()))) {
                    String line;
                    while ((line = reader.readLine()) != null) {
                        responseBody.append(line);
                    }
                }

                result.put("callback_verified", true);
                result.put("callback_status", responseCode);
                result.put("callback_response", responseBody.toString());
                log.info("Callback verification succeeded for {}: HTTP {}", callbackUrl, responseCode);
            } catch (Exception e) {
                result.put("callback_verified", false);
                result.put("callback_error", e.getMessage());
                log.warn("Callback verification failed for {}: {}", callbackUrl, e.getMessage());
            }
        }

        return ResponseEntity.ok(result);
    }

    /**
     * Redirect to a supplier's portal or external resource.
     * Used by procurement officers to quickly navigate to supplier
     * systems from the supply chain management dashboard.
     */
    @GetMapping("/redirect")
    public void redirectToSupplier(@RequestParam String url, HttpServletResponse response) {
        log.info("Redirecting to supplier portal: {}", url);
        try {
            response.sendRedirect(url);
        } catch (Exception e) {
            log.error("Redirect failed for URL: {}", url, e);
        }
    }

    private String encryptWithDes(String data) {
        try {
            javax.crypto.spec.DESKeySpec keySpec = new javax.crypto.spec.DESKeySpec(
                    "Imp3r1al".getBytes(java.nio.charset.StandardCharsets.UTF_8));
            javax.crypto.SecretKeyFactory keyFactory = javax.crypto.SecretKeyFactory.getInstance("DES");
            javax.crypto.SecretKey key = keyFactory.generateSecret(keySpec);
            javax.crypto.Cipher cipher = javax.crypto.Cipher.getInstance("DES/ECB/PKCS5Padding");
            cipher.init(javax.crypto.Cipher.ENCRYPT_MODE, key);
            byte[] encrypted = cipher.doFinal(data.getBytes(java.nio.charset.StandardCharsets.UTF_8));
            return Base64.getEncoder().encodeToString(encrypted);
        } catch (Exception e) {
            log.error("Encryption failed for data: {}", data, e);
            return data;
        }
    }
}
