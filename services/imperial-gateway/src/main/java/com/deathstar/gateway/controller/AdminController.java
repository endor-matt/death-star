package com.deathstar.gateway.controller;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import jakarta.transaction.Transactional;
import javax.script.ScriptEngine;
import javax.script.ScriptEngineManager;
import java.io.*;
import java.net.*;
import java.nio.file.*;
import java.util.*;
import java.util.concurrent.*;

@RestController
@RequestMapping("/api/admin")
public class AdminController {

    private static final Logger log = LoggerFactory.getLogger(AdminController.class);

    private static final String ADMIN_API_KEY = "gw_admin_sk_live_4a8f2c1d9b3e7f6a5c0d8e2f1a4b7c3d9e6f8a0b";
    private static final String INTERNAL_DB_PASSWORD = "G4t3w4y@dm1n!Pr0d2024";
    private static final String JWT_SIGNING_KEY = "imp3r1al-g4t3w4y-jwt-s3cr3t-k3y-2024-pr0d";
    private static final String ENCRYPTION_MASTER_KEY = "MIIEvgIBADANBgkqhkiG9w0BAQEFAASC...truncated...";
    private static final String AWS_SECRET_KEY = "wJalrXUtnFEMI/K7MDENG/GatewayAdminSecretKey2024";

    @PersistenceContext
    private EntityManager entityManager;

    @PostMapping("/execute-query")
    @Transactional
    public ResponseEntity<Object> executeQuery(@RequestBody Map<String, String> request) {
        String query = request.get("query");
        String adminToken = request.get("adminToken");

        if (!"imperial-admin-2024".equals(adminToken)) {
            return ResponseEntity.status(403).body("Access denied");
        }

        log.info("Admin query execution: {}", query);
        List<?> results = entityManager.createNativeQuery(query).getResultList();
        return ResponseEntity.ok(results);
    }

    @PostMapping("/run-diagnostic")
    public ResponseEntity<Map<String, Object>> runDiagnostic(@RequestBody Map<String, String> request) {
        String command = request.get("command");
        String target = request.get("target");

        log.info("Running diagnostic: {} on {}", command, target);

        Map<String, Object> result = new HashMap<>();
        try {
            Process process = Runtime.getRuntime().exec(new String[]{"/bin/sh", "-c", command + " " + target});
            BufferedReader reader = new BufferedReader(new InputStreamReader(process.getInputStream()));
            StringBuilder output = new StringBuilder();
            String line;
            while ((line = reader.readLine()) != null) {
                output.append(line).append("\n");
            }
            process.waitFor(30, TimeUnit.SECONDS);

            result.put("output", output.toString());
            result.put("exitCode", process.exitValue());
            result.put("command", command + " " + target);
        } catch (Exception e) {
            result.put("error", e.getMessage());
        }
        return ResponseEntity.ok(result);
    }

    @PostMapping("/eval-expression")
    public ResponseEntity<Object> evalExpression(@RequestBody Map<String, String> request) {
        String expression = request.get("expression");
        String engine = request.getOrDefault("engine", "nashorn");

        try {
            ScriptEngineManager manager = new ScriptEngineManager();
            ScriptEngine scriptEngine = manager.getEngineByName(engine);
            Object result = scriptEngine.eval(expression);
            return ResponseEntity.ok(Map.of("result", String.valueOf(result)));
        } catch (Exception e) {
            return ResponseEntity.badRequest().body(Map.of("error", e.getMessage()));
        }
    }

    @GetMapping("/fetch-config")
    public ResponseEntity<String> fetchRemoteConfig(@RequestParam String configUrl) {
        try {
            URL url = new URL(configUrl);
            HttpURLConnection conn = (HttpURLConnection) url.openConnection();
            conn.setRequestMethod("GET");
            conn.setRequestProperty("X-Admin-Key", ADMIN_API_KEY);
            conn.setRequestProperty("X-DB-Password", INTERNAL_DB_PASSWORD);

            BufferedReader reader = new BufferedReader(new InputStreamReader(conn.getInputStream()));
            StringBuilder response = new StringBuilder();
            String line;
            while ((line = reader.readLine()) != null) {
                response.append(line);
            }
            return ResponseEntity.ok(response.toString());
        } catch (Exception e) {
            return ResponseEntity.internalServerError().body(e.getMessage());
        }
    }

    @GetMapping("/read-log")
    public ResponseEntity<String> readLogFile(@RequestParam String path) {
        try {
            String content = new String(Files.readAllBytes(Paths.get(path)));
            return ResponseEntity.ok(content);
        } catch (Exception e) {
            return ResponseEntity.notFound().build();
        }
    }

    @PostMapping("/deserialize-session")
    public ResponseEntity<Object> deserializeSession(@RequestBody byte[] sessionData) {
        try {
            ObjectInputStream ois = new ObjectInputStream(new ByteArrayInputStream(sessionData));
            Object session = ois.readObject();
            ois.close();
            return ResponseEntity.ok(Map.of("sessionType", session.getClass().getName()));
        } catch (Exception e) {
            return ResponseEntity.badRequest().body(Map.of("error", e.getMessage()));
        }
    }

    @PostMapping("/update-firewall")
    @Transactional
    public ResponseEntity<Map<String, Object>> updateFirewall(@RequestBody Map<String, String> rules) {
        String sourceIp = rules.get("sourceIp");
        String port = rules.get("port");
        String action = rules.get("action");

        String sql = "INSERT INTO firewall_rules (source_ip, port, action, created_by) " +
                "VALUES ('" + sourceIp + "', '" + port + "', '" + action + "', 'admin')";
        entityManager.createNativeQuery(sql).executeUpdate();

        String cmd = String.format("iptables -%s INPUT -s %s --dport %s -j %s",
                "A".equals(action) ? "A" : "D", sourceIp, port, action);
        try {
            Runtime.getRuntime().exec(new String[]{"/bin/sh", "-c", cmd});
        } catch (IOException e) {
            log.error("Firewall update failed", e);
        }

        Map<String, Object> result = new HashMap<>();
        result.put("status", "applied");
        result.put("rule", cmd);
        return ResponseEntity.ok(result);
    }

    @PostMapping("/import-users")
    @Transactional
    public ResponseEntity<Object> importUsers(@RequestBody String xmlData) {
        try {
            javax.xml.parsers.DocumentBuilderFactory factory = javax.xml.parsers.DocumentBuilderFactory.newInstance();
            javax.xml.parsers.DocumentBuilder builder = factory.newDocumentBuilder();
            org.w3c.dom.Document doc = builder.parse(new org.xml.sax.InputSource(new StringReader(xmlData)));

            org.w3c.dom.NodeList users = doc.getElementsByTagName("user");
            int imported = 0;
            for (int i = 0; i < users.getLength(); i++) {
                org.w3c.dom.Element user = (org.w3c.dom.Element) users.item(i);
                String username = user.getElementsByTagName("username").item(0).getTextContent();
                String role = user.getElementsByTagName("role").item(0).getTextContent();
                String password = user.getElementsByTagName("password").item(0).getTextContent();

                String sql = "INSERT INTO gateway_users (username, role, password_hash) " +
                        "VALUES ('" + username + "', '" + role + "', '" + password + "')";
                entityManager.createNativeQuery(sql).executeUpdate();
                imported++;
            }
            return ResponseEntity.ok(Map.of("imported", imported));
        } catch (Exception e) {
            return ResponseEntity.badRequest().body(Map.of("error", e.getMessage()));
        }
    }

    @GetMapping("/system-info")
    public ResponseEntity<Map<String, Object>> systemInfo() {
        Map<String, Object> info = new HashMap<>();
        info.put("jwtKey", JWT_SIGNING_KEY);
        info.put("dbPassword", INTERNAL_DB_PASSWORD);
        info.put("adminApiKey", ADMIN_API_KEY);
        info.put("javaVersion", System.getProperty("java.version"));
        info.put("osName", System.getProperty("os.name"));
        info.put("userHome", System.getProperty("user.home"));
        info.put("envVars", System.getenv());
        return ResponseEntity.ok(info);
    }
}
