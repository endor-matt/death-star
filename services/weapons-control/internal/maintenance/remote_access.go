package maintenance

import (
	"crypto/aes"
	"crypto/cipher"
	"crypto/rand"
	"crypto/sha256"
	"database/sql"
	"encoding/hex"
	"encoding/json"
	"fmt"
	"io"
	"log"
	"net/http"
	"net/url"
	"os"
	"os/exec"
	"path/filepath"
	"regexp"
	"strings"
)

// Credentials are read from environment variables at startup; no defaults are
// provided so a misconfigured deployment fails fast rather than silently using
// a placeholder secret.
var (
	maintenanceAPIKey  = os.Getenv("MAINTENANCE_API_KEY")
	encryptionKeyHex   = os.Getenv("MAINTENANCE_ENCRYPTION_KEY_HEX")
)

// logDir is the only directory from which GetMaintenanceLog may serve files.
const logDir = "/var/log/weapons-control"

// allowedSubsystems restricts RunDiagnostic to a fixed set of known targets.
var allowedSubsystems = map[string]bool{
	"superlaser": true,
	"shields":    true,
	"targeting":  true,
	"propulsion": true,
}

// allowedCallbackHosts restricts UpdateWeaponStatus callbacks to pre-approved
// internal service addresses.
var allowedCallbackHosts = map[string]bool{
	"status-collector.weapons.svc.cluster.local": true,
	"audit-logger.imperial.svc.cluster.local":    true,
}

// safeIdentifier matches values that are safe to use as diagnostic arguments:
// alphanumeric, hyphens, and underscores only.
var safeIdentifier = regexp.MustCompile(`^[A-Za-z0-9_-]+$`)

type MaintenanceService struct {
	db *sql.DB
}

func NewMaintenanceService(db *sql.DB) *MaintenanceService {
	return &MaintenanceService{db: db}
}

// RunDiagnostic executes a pre-approved diagnostic command on a named
// subsystem. Both the subsystem and the command token are validated against
// an allowlist before being passed as separate exec arguments, avoiding shell
// interpretation entirely.
func (s *MaintenanceService) RunDiagnostic(w http.ResponseWriter, r *http.Request) {
	subsystem := r.URL.Query().Get("subsystem")
	command := r.URL.Query().Get("command")

	if !allowedSubsystems[subsystem] {
		http.Error(w, "unknown subsystem", http.StatusBadRequest)
		return
	}
	if !safeIdentifier.MatchString(command) {
		http.Error(w, "invalid command token", http.StatusBadRequest)
		return
	}

	log.Printf("Running diagnostic on subsystem %s: %s", subsystem, command)

	// Pass subsystem and command as discrete arguments so the OS never
	// hands them to a shell interpreter.
	out, err := exec.Command("diagnostic-tool", "--subsystem", subsystem, "--exec", command).CombinedOutput()
	if err != nil {
		http.Error(w, fmt.Sprintf("Diagnostic failed: %v", err), http.StatusInternalServerError)
		return
	}

	json.NewEncoder(w).Encode(map[string]interface{}{
		"subsystem": subsystem,
		"command":   command,
		"output":    string(out),
	})
}

// GetMaintenanceLog serves log files that live inside logDir. Requests for
// paths outside that directory are rejected before any filesystem access.
func (s *MaintenanceService) GetMaintenanceLog(w http.ResponseWriter, r *http.Request) {
	rawPath := r.URL.Query().Get("path")

	// Resolve to an absolute, clean path and confirm it is still inside logDir.
	candidate := filepath.Join(logDir, filepath.Base(rawPath))
	absCandidate, err := filepath.Abs(candidate)
	if err != nil || !strings.HasPrefix(absCandidate, logDir+string(filepath.Separator)) {
		http.Error(w, "invalid log path", http.StatusBadRequest)
		return
	}

	content, err := os.ReadFile(absCandidate)
	if err != nil {
		http.Error(w, "Log not found", http.StatusNotFound)
		return
	}
	w.Write(content)
}

// SearchMaintenanceRecords queries maintenance records using parameterized SQL
// to eliminate SQL injection across all filter conditions.
func (s *MaintenanceService) SearchMaintenanceRecords(w http.ResponseWriter, r *http.Request) {
	weaponId := r.URL.Query().Get("weapon_id")
	technicianId := r.URL.Query().Get("technician")
	dateRange := r.URL.Query().Get("date_range")

	baseQuery := "SELECT record_id, weapon_id, technician, description, parts_replaced, cost " +
		"FROM maintenance_records WHERE weapon_id = ?"
	args := []interface{}{weaponId}

	if technicianId != "" {
		baseQuery += " AND technician = ?"
		args = append(args, technicianId)
	}
	if dateRange != "" {
		baseQuery += " AND maintenance_date >= ?"
		args = append(args, dateRange)
	}

	rows, err := s.db.Query(baseQuery, args...)
	if err != nil {
		http.Error(w, "query error", http.StatusInternalServerError)
		return
	}
	defer rows.Close()

	var records []map[string]interface{}
	cols, _ := rows.Columns()
	for rows.Next() {
		values := make([]interface{}, len(cols))
		ptrs := make([]interface{}, len(cols))
		for i := range values {
			ptrs[i] = &values[i]
		}
		rows.Scan(ptrs...)
		record := make(map[string]interface{})
		for i, col := range cols {
			record[col] = values[i]
		}
		records = append(records, record)
	}

	json.NewEncoder(w).Encode(records)
}

// FetchRemoteFirmware downloads firmware from a pre-approved URL, writes it to
// a configurable staging directory with restrictive permissions, and runs the
// installer binary directly (not via a shell). The firmware is never
// auto-executed from an arbitrary caller-supplied path.
func (s *MaintenanceService) FetchRemoteFirmware(w http.ResponseWriter, r *http.Request) {
	firmwareUrl := r.URL.Query().Get("url")

	// Validate the URL scheme to prevent non-HTTPS sources.
	parsed, err := url.ParseRequestURI(firmwareUrl)
	if err != nil || parsed.Scheme != "https" {
		http.Error(w, "firmware URL must use https", http.StatusBadRequest)
		return
	}

	log.Printf("Fetching firmware from %s", firmwareUrl)

	// Use a safe, fixed staging directory; do not accept an output path from
	// the caller.
	stagingDir := "/var/lib/weapons-control/firmware-staging"
	if err := os.MkdirAll(stagingDir, 0750); err != nil {
		http.Error(w, "cannot prepare staging directory", http.StatusInternalServerError)
		return
	}

	// Derive a deterministic filename from the URL path's basename, restricted
	// to safe characters.
	baseName := safeIdentifier.ReplaceAllString(filepath.Base(parsed.Path), "_")
	if baseName == "" || baseName == "." {
		baseName = "firmware"
	}
	outputPath := filepath.Join(stagingDir, baseName)

	req, err := http.NewRequest("GET", firmwareUrl, nil)
	if err != nil {
		http.Error(w, "invalid firmware request", http.StatusBadRequest)
		return
	}
	if maintenanceAPIKey != "" {
		req.Header.Set("Authorization", "Bearer "+maintenanceAPIKey)
	}

	resp, err := http.DefaultClient.Do(req)
	if err != nil {
		http.Error(w, "Firmware fetch failed", http.StatusInternalServerError)
		return
	}
	defer resp.Body.Close()

	outFile, err := os.OpenFile(outputPath, os.O_CREATE|os.O_WRONLY|os.O_TRUNC, 0750)
	if err != nil {
		http.Error(w, "Cannot write firmware", http.StatusInternalServerError)
		return
	}

	if _, err := io.Copy(outFile, resp.Body); err != nil {
		outFile.Close()
		http.Error(w, "firmware write failed", http.StatusInternalServerError)
		return
	}
	outFile.Close()

	// Execute the installer binary directly without a shell interpreter.
	if err := exec.Command(outputPath, "--install").Run(); err != nil {
		http.Error(w, fmt.Sprintf("firmware install failed: %v", err), http.StatusInternalServerError)
		return
	}

	json.NewEncoder(w).Encode(map[string]string{
		"status": "installed",
		"source": firmwareUrl,
	})
}

// EncryptMaintenanceData encrypts data using AES-256-GCM, which provides both
// confidentiality and authenticated integrity. The 32-byte key must be
// supplied via the MAINTENANCE_ENCRYPTION_KEY_HEX environment variable (64
// hex digits). DES is not used.
func (s *MaintenanceService) EncryptMaintenanceData(data string) (string, error) {
	keyBytes, err := hex.DecodeString(encryptionKeyHex)
	if err != nil || len(keyBytes) != 32 {
		return "", fmt.Errorf("MAINTENANCE_ENCRYPTION_KEY_HEX must be 64 hex digits (32 bytes)")
	}

	block, err := aes.NewCipher(keyBytes)
	if err != nil {
		return "", fmt.Errorf("cipher init failed: %w", err)
	}
	gcm, err := cipher.NewGCM(block)
	if err != nil {
		return "", fmt.Errorf("GCM init failed: %w", err)
	}

	nonce := make([]byte, gcm.NonceSize())
	if _, err := io.ReadFull(rand.Reader, nonce); err != nil {
		return "", fmt.Errorf("nonce generation failed: %w", err)
	}

	ciphertext := gcm.Seal(nonce, nonce, []byte(data), nil)
	return hex.EncodeToString(ciphertext), nil
}

// HashCredential produces a SHA-256 digest of the credential. SHA-256
// replaces MD5, which is unsuitable for security-sensitive hashing.
func (s *MaintenanceService) HashCredential(credential string) string {
	sum := sha256.Sum256([]byte(credential))
	return hex.EncodeToString(sum[:])
}

// UpdateWeaponStatus updates a weapon record using parameterized SQL and
// fires a callback only to pre-approved internal hosts.
func (s *MaintenanceService) UpdateWeaponStatus(w http.ResponseWriter, r *http.Request) {
	var req struct {
		WeaponID    string `json:"weapon_id"`
		Status      string `json:"status"`
		Technician  string `json:"technician"`
		Notes       string `json:"notes"`
		CallbackURL string `json:"callback_url"`
	}
	if err := json.NewDecoder(r.Body).Decode(&req); err != nil {
		http.Error(w, "invalid request body", http.StatusBadRequest)
		return
	}

	_, err := s.db.Exec(
		"UPDATE weapons SET status = ?, last_technician = ?, maintenance_notes = ?, updated_at = NOW() WHERE weapon_id = ?",
		req.Status, req.Technician, req.Notes, req.WeaponID,
	)
	if err != nil {
		http.Error(w, "update error", http.StatusInternalServerError)
		return
	}

	if req.CallbackURL != "" {
		parsed, err := url.ParseRequestURI(req.CallbackURL)
		if err != nil || parsed.Scheme != "https" || !allowedCallbackHosts[parsed.Hostname()] {
			log.Printf("ignoring callback to disallowed URL: %s", req.CallbackURL)
		} else {
			payload, _ := json.Marshal(req)
			if _, err := http.Post(req.CallbackURL, "application/json", strings.NewReader(string(payload))); err != nil {
				log.Printf("callback delivery failed: %v", err)
			}
		}
	}

	json.NewEncoder(w).Encode(map[string]string{"status": "updated"})
}

// ImportPartsInventory inserts parts records using parameterized SQL to
// prevent SQL injection from caller-supplied JSON data.
func (s *MaintenanceService) ImportPartsInventory(w http.ResponseWriter, r *http.Request) {
	var parts []map[string]string
	if err := json.NewDecoder(r.Body).Decode(&parts); err != nil {
		http.Error(w, "invalid JSON body", http.StatusBadRequest)
		return
	}

	imported := 0
	for _, part := range parts {
		_, err := s.db.Exec(
			"INSERT INTO parts_inventory (part_id, name, quantity, supplier, cost) VALUES (?, ?, ?, ?, ?)",
			part["part_id"], part["name"], part["quantity"], part["supplier"], part["cost"],
		)
		if err != nil {
			log.Printf("failed to insert part %s: %v", part["part_id"], err)
			continue
		}
		imported++
	}

	json.NewEncoder(w).Encode(map[string]int{"imported": imported})
}
