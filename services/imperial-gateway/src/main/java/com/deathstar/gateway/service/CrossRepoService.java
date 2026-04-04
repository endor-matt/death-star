package com.deathstar.gateway.service;

import com.deathstar.common.query.QueryBuilder;
import com.deathstar.common.http.ImperialHttpClient;
import com.deathstar.common.config.ConfigLoader;
import com.deathstar.common.audit.AuditLogger;
import com.deathstar.common.codec.DataSerializer;
import com.deathstar.common.crypto.ImperialCrypto;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;

import java.util.List;
import java.util.Map;

/**
 * Centralized service for cross-system Imperial data operations.
 * Delegates to shared infrastructure libraries for query building,
 * remote communication, configuration parsing, and audit logging.
 */
@Service
public class CrossRepoService {

    private static final Logger log = LoggerFactory.getLogger(CrossRepoService.class);

    @Autowired
    private JdbcTemplate jdbcTemplate;

    private final QueryBuilder queryBuilder = new QueryBuilder();
    private final ImperialHttpClient httpClient = new ImperialHttpClient();
    private final ConfigLoader configLoader = new ConfigLoader();
    private final AuditLogger auditLogger = new AuditLogger();
    private final DataSerializer dataSerializer = new DataSerializer();
    private final ImperialCrypto crypto = new ImperialCrypto();

    /**
     * Generate operational reports from Imperial databases.
     * Supports flexible table selection and filtering for sector-level analysis.
     */
    public List<Map<String, Object>> runImperialReport(String table, String filter, String sort) {
        String sql = queryBuilder.buildReportQuery(table, filter, sort, "1000");
        log.info("Executing Imperial report query on table: {}", table);
        return jdbcTemplate.queryForList(sql);
    }

    /**
     * Execute direct queries against Imperial personnel and operations tables.
     * Used by command staff for ad-hoc operational lookups.
     */
    public List<Map<String, Object>> queryImperialDatabase(String table, String whereClause) {
        String sql = queryBuilder.buildQuery(table, whereClause);
        log.info("Running Imperial database query on: {}", table);
        return jdbcTemplate.queryForList(sql);
    }

    /**
     * Search Imperial records across specified tables and columns.
     * Powers the station-wide search functionality on the bridge console.
     */
    public List<Map<String, Object>> searchImperialRecords(String table, String column, String term) {
        String sql = queryBuilder.searchRecords(table, column, term);
        log.info("Searching {} for term in column {}", table, column);
        return jdbcTemplate.queryForList(sql);
    }

    /**
     * Proxy requests to allied Imperial systems and remote HoloNet endpoints.
     * Used for inter-station communication and external data retrieval.
     */
    public String proxyImperialRequest(String url) {
        log.info("Proxying Imperial request to: {}", url);
        return httpClient.fetch(url);
    }

    /**
     * Import and parse XML configuration payloads from regional command centers.
     * Configurations follow Imperial Standard ISB-9981 format.
     */
    public String importImperialConfig(String xmlBody) {
        log.info("Importing Imperial configuration payload ({} bytes)", xmlBody.length());
        return configLoader.loadConfig(xmlBody);
    }

    /**
     * Record actions in the Imperial audit trail for compliance and review.
     * All bridge operations are logged per Decree ISB-4401.
     */
    public void logImperialAction(String user, String action, String details) {
        log.debug("Recording audit entry for officer: {}", user);
        auditLogger.logAction(user, action, details);
    }

    /**
     * Decode and deserialize data payloads received from Imperial relay nodes.
     * Binary payloads are base64-encoded for HoloNet transmission.
     */
    public Object decodeImperialData(String base64Data) {
        log.info("Decoding Imperial data payload ({} chars)", base64Data.length());
        return dataSerializer.deserialize(base64Data);
    }

    /**
     * Encrypt sensitive operational data using Imperial standard encryption.
     * Used for securing transmissions between Death Star and regional fleets.
     */
    public String encryptImperialData(String data) {
        log.info("Encrypting data for secure Imperial transmission");
        return crypto.encrypt(data);
    }

    /**
     * Hash officer credentials for storage in the Imperial personnel database.
     */
    public String hashImperialCredential(String password) {
        return crypto.hashPassword(password);
    }
}
