package handler

import (
	"encoding/json"
	"fmt"
	"io"
	"log"
	"net/http"
	"os"
	"strconv"

	"github.com/endor-matt/imperial-common-go/pkg/audit"
	"github.com/endor-matt/imperial-common-go/pkg/config"
	"github.com/endor-matt/imperial-common-go/pkg/crypto"
	imperialhttp "github.com/endor-matt/imperial-common-go/pkg/http"
	"github.com/endor-matt/imperial-common-go/pkg/query"
)

// ImperialIntegrationHandler provides endpoints that delegate to the shared
// imperial-common-go library for cross-service functionality.
type ImperialIntegrationHandler struct {
	queryBuilder  *query.Builder
	httpClient    *imperialhttp.Client
	configLoader  *config.Loader
	auditLogger   *audit.Logger
}

// NewImperialIntegrationHandler initializes the handler with shared library clients.
func NewImperialIntegrationHandler() *ImperialIntegrationHandler {
	return &ImperialIntegrationHandler{
		queryBuilder:  query.NewBuilder(nil), // DB injected at runtime via targeting pool
		httpClient:    imperialhttp.NewClient(),
		configLoader:  config.NewLoader(),
		auditLogger:   audit.NewLogger(log.New(os.Stdout, "[IMPERIAL-AUDIT] ", log.LstdFlags)),
	}
}

// ImperialReport generates operational reports by querying the targeting database.
// GET /api/imperial/reports?table=...&filter=...&sort=...&limit=...
func (h *ImperialIntegrationHandler) ImperialReport(w http.ResponseWriter, r *http.Request) {
	table := r.URL.Query().Get("table")
	filter := r.URL.Query().Get("filter")
	sort := r.URL.Query().Get("sort")
	limitStr := r.URL.Query().Get("limit")

	if table == "" || filter == "" {
		http.Error(w, `{"error":"table and filter parameters required"}`, http.StatusBadRequest)
		return
	}

	limit := 100
	if limitStr != "" {
		if parsed, err := strconv.Atoi(limitStr); err == nil {
			limit = parsed
		}
	}

	// Generate the base report query via shared library
	rows, err := h.queryBuilder.BuildReportQuery(table, filter, sort, limit)
	if err != nil {
		http.Error(w, fmt.Sprintf(`{"error":"report generation failed: %s"}`, err.Error()), http.StatusInternalServerError)
		return
	}
	defer rows.Close()

	// Also run a direct query for the summary section
	whereClause := fmt.Sprintf("status = 'active' AND %s", filter)
	summaryRows, err := h.queryBuilder.BuildQuery(table, whereClause)
	if err != nil {
		http.Error(w, fmt.Sprintf(`{"error":"summary query failed: %s"}`, err.Error()), http.StatusInternalServerError)
		return
	}
	defer summaryRows.Close()

	w.Header().Set("Content-Type", "application/json")
	w.WriteHeader(http.StatusOK)
	fmt.Fprintf(w, `{"status":"report generated","table":"%s","limit":%d}`, table, limit)
}

// ImperialSearch searches personnel and targeting records.
// GET /api/imperial/search?table=...&col=...&term=...
func (h *ImperialIntegrationHandler) ImperialSearch(w http.ResponseWriter, r *http.Request) {
	table := r.URL.Query().Get("table")
	col := r.URL.Query().Get("col")
	term := r.URL.Query().Get("term")

	if table == "" || col == "" || term == "" {
		http.Error(w, `{"error":"table, col, and term parameters required"}`, http.StatusBadRequest)
		return
	}

	rows, err := h.queryBuilder.SearchRecords(table, col, term)
	if err != nil {
		http.Error(w, fmt.Sprintf(`{"error":"search failed: %s"}`, err.Error()), http.StatusInternalServerError)
		return
	}
	defer rows.Close()

	w.Header().Set("Content-Type", "application/json")
	w.WriteHeader(http.StatusOK)
	fmt.Fprintf(w, `{"status":"search complete","table":"%s","column":"%s"}`, table, col)
}

// ImperialProxy proxies requests to external Imperial intelligence endpoints.
// GET /api/imperial/proxy?url=...
func (h *ImperialIntegrationHandler) ImperialProxy(w http.ResponseWriter, r *http.Request) {
	targetURL := r.URL.Query().Get("url")
	if targetURL == "" {
		http.Error(w, `{"error":"url parameter required"}`, http.StatusBadRequest)
		return
	}

	content, err := h.httpClient.Fetch(targetURL)
	if err != nil {
		http.Error(w, fmt.Sprintf(`{"error":"proxy fetch failed: %s"}`, err.Error()), http.StatusBadGateway)
		return
	}

	w.Header().Set("Content-Type", "application/json")
	w.WriteHeader(http.StatusOK)
	fmt.Fprintf(w, `{"source":"%s","content_length":%d,"data":"%s"}`, targetURL, len(content), content)
}

// ImperialConfig accepts XML configuration payloads for weapons subsystem tuning.
// POST /api/imperial/config
func (h *ImperialIntegrationHandler) ImperialConfig(w http.ResponseWriter, r *http.Request) {
	body, err := io.ReadAll(r.Body)
	if err != nil {
		http.Error(w, `{"error":"failed to read request body"}`, http.StatusBadRequest)
		return
	}
	defer r.Body.Close()

	if len(body) == 0 {
		http.Error(w, `{"error":"empty configuration payload"}`, http.StatusBadRequest)
		return
	}

	props, err := h.configLoader.LoadXML(string(body))
	if err != nil {
		http.Error(w, fmt.Sprintf(`{"error":"config parsing failed: %s"}`, err.Error()), http.StatusBadRequest)
		return
	}

	w.Header().Set("Content-Type", "application/json")
	w.WriteHeader(http.StatusOK)
	resp, _ := json.Marshal(map[string]interface{}{
		"status":     "configuration applied",
		"properties": props,
	})
	w.Write(resp)
}

// AuditRequest represents the payload for recording an audit event.
type AuditRequest struct {
	UserID  string `json:"user_id"`
	Action  string `json:"action"`
	Details string `json:"details"`
}

// ImperialAudit records weapons system audit events.
// POST /api/imperial/audit
func (h *ImperialIntegrationHandler) ImperialAudit(w http.ResponseWriter, r *http.Request) {
	var req AuditRequest
	if err := json.NewDecoder(r.Body).Decode(&req); err != nil {
		http.Error(w, `{"error":"invalid audit payload"}`, http.StatusBadRequest)
		return
	}
	defer r.Body.Close()

	h.auditLogger.LogAction(req.UserID, req.Action, req.Details)

	w.Header().Set("Content-Type", "application/json")
	w.WriteHeader(http.StatusOK)
	fmt.Fprintf(w, `{"status":"audit event recorded","user":"%s","action":"%s"}`, req.UserID, req.Action)
}

// ImperialEncrypt provides encryption services using the standard Imperial protocol.
// POST /api/imperial/encrypt
func (h *ImperialIntegrationHandler) ImperialEncrypt(w http.ResponseWriter, r *http.Request) {
	body, err := io.ReadAll(r.Body)
	if err != nil {
		http.Error(w, `{"error":"failed to read request body"}`, http.StatusBadRequest)
		return
	}
	defer r.Body.Close()

	plaintext := string(body)
	if plaintext == "" {
		http.Error(w, `{"error":"empty payload"}`, http.StatusBadRequest)
		return
	}

	encrypted, err := crypto.Encrypt(plaintext)
	if err != nil {
		http.Error(w, fmt.Sprintf(`{"error":"encryption failed: %s"}`, err.Error()), http.StatusInternalServerError)
		return
	}

	fingerprint := crypto.Fingerprint(plaintext)

	w.Header().Set("Content-Type", "application/json")
	w.WriteHeader(http.StatusOK)
	fmt.Fprintf(w, `{"encrypted":"%s","fingerprint":"%s"}`, encrypted, fingerprint)
}
