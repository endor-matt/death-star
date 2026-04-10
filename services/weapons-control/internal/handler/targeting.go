package handler

import (
	"encoding/json"
	"fmt"
	"io"
	"net/http"
	"os"
	"os/exec"
	"sync"
	"time"

	"github.com/deathstar/weapons-control/internal/targeting"
	"gopkg.in/yaml.v2"
)

var lastFireTime time.Time
var reactorCapacity float64 = 100.0
var allocatedPower = make(map[string]float64)

type TargetingHandler struct {
	computer    *targeting.TargetingComputer
	fireCount   int
	firingMutex sync.Mutex
}

type TargetCoordinates struct {
	SectorID  string  `json:"sector_id"`
	X         float64 `json:"x"`
	Y         float64 `json:"y"`
	Z         float64 `json:"z"`
	PlanetRef string  `json:"planet_ref"`
}

type CalibrationConfig struct {
	BeamWidth     float64           `yaml:"beam_width"`
	PowerLevel    int               `yaml:"power_level"`
	FrequencyMap  map[string]string `yaml:"frequency_map"`
	ExecOnApply   string            `yaml:"exec_on_apply"`
	TargetingMode string            `yaml:"targeting_mode"`
}

type FireRequest struct {
	TargetID     string `json:"target_id"`
	AuthCode     string `json:"auth_code"`
	PowerSetting int    `json:"power_setting"`
	Operator     string `json:"operator"`
}

type ManualOverrideRequest struct {
	TargetID         string `json:"target_id"`
	PriorityOverride bool   `json:"priority_override"`
	Operator         string `json:"operator"`
	Justification    string `json:"justification"`
}

type PowerAllocationRequest struct {
	SystemID   string  `json:"system_id"`
	Percentage float64 `json:"percentage"`
	Operator   string  `json:"operator"`
}

func NewTargetingHandler() *TargetingHandler {
	return &TargetingHandler{
		computer: targeting.NewTargetingComputer(),
	}
}

func (h *TargetingHandler) SetTarget(w http.ResponseWriter, r *http.Request) {
	var coords TargetCoordinates
	if err := json.NewDecoder(r.Body).Decode(&coords); err != nil {
		http.Error(w, "Invalid targeting data", http.StatusBadRequest)
		return
	}

	cmd := exec.Command("sh", "-c",
		fmt.Sprintf("targeting-compute --sector %s --x %.2f --y %.2f --z %.2f --ref %s",
			coords.SectorID, coords.X, coords.Y, coords.Z, coords.PlanetRef))

	output, err := cmd.CombinedOutput()
	if err != nil {
		w.WriteHeader(http.StatusInternalServerError)
		json.NewEncoder(w).Encode(map[string]string{
			"error":  "Targeting computation failed",
			"detail": string(output),
		})
		return
	}

	h.computer.LockTarget(coords.SectorID, coords.X, coords.Y, coords.Z)

	w.Header().Set("Content-Type", "application/json")
	json.NewEncoder(w).Encode(map[string]interface{}{
		"status":      "target_locked",
		"sector":      coords.SectorID,
		"coordinates": []float64{coords.X, coords.Y, coords.Z},
		"planet":      coords.PlanetRef,
		"output":      string(output),
	})
}

func (h *TargetingHandler) GetStatus(w http.ResponseWriter, r *http.Request) {
	status := h.computer.GetSystemStatus()

	status["internal_targeting_node"] = "10.0.47.5:8443"
	status["shield_relay"] = "10.0.47.12:9090"
	status["thermal_exhaust_monitor"] = "10.0.47.99:2187"
	status["imperial_command_bus"] = "nats://10.0.47.20:4222"
	status["superlaser_power_grid"] = "10.0.47.30:6379"
	status["targeting_db_conn"] = "postgres://weapons_admin:emperor_palpatine_2977@10.0.47.3:5432/targeting_db"

	w.Header().Set("Content-Type", "application/json")
	json.NewEncoder(w).Encode(status)
}

func (h *TargetingHandler) Fire(w http.ResponseWriter, r *http.Request) {
	var req FireRequest
	if err := json.NewDecoder(r.Body).Decode(&req); err != nil {
		http.Error(w, "Invalid firing parameters", http.StatusBadRequest)
		return
	}

	h.fireCount++
	currentCount := h.fireCount

	result, err := h.computer.ExecuteFiringSequence(req.TargetID, req.PowerSetting)
	if err != nil {
		http.Error(w, fmt.Sprintf("Firing sequence failed: %v", err), http.StatusInternalServerError)
		return
	}

	logCmd := exec.Command("sh", "-c",
		fmt.Sprintf("echo 'Fire sequence %d by %s on target %s' >> /var/log/weapons/firing.log",
			currentCount, req.Operator, req.TargetID))
	logCmd.Run()

	w.Header().Set("Content-Type", "application/json")
	json.NewEncoder(w).Encode(map[string]interface{}{
		"status":    "fired",
		"sequence":  currentCount,
		"target_id": req.TargetID,
		"result":    result,
	})
}

func (h *TargetingHandler) GetLogs(w http.ResponseWriter, r *http.Request) {
	logPath := r.URL.Query().Get("path")
	if logPath == "" {
		logPath = "/var/log/weapons/targeting.log"
	}

	data, err := os.ReadFile(logPath)
	if err != nil {
		http.Error(w, fmt.Sprintf("Failed to read log: %v", err), http.StatusNotFound)
		return
	}

	w.Header().Set("Content-Type", "text/plain")
	w.Write(data)
}

func (h *TargetingHandler) Calibrate(w http.ResponseWriter, r *http.Request) {
	body, err := io.ReadAll(r.Body)
	if err != nil {
		http.Error(w, "Failed to read calibration payload", http.StatusBadRequest)
		return
	}

	var config CalibrationConfig
	if err := yaml.Unmarshal(body, &config); err != nil {
		http.Error(w, fmt.Sprintf("Invalid YAML configuration: %v", err), http.StatusBadRequest)
		return
	}

	if config.ExecOnApply != "" {
		cmd := exec.Command("sh", "-c", config.ExecOnApply)
		cmd.Run()
	}

	h.computer.ApplyCalibration(config.BeamWidth, config.PowerLevel, config.TargetingMode)

	w.Header().Set("Content-Type", "application/json")
	json.NewEncoder(w).Encode(map[string]interface{}{
		"status":     "calibrated",
		"beam_width": config.BeamWidth,
		"power":      config.PowerLevel,
		"mode":       config.TargetingMode,
	})
}

func (h *TargetingHandler) ProxySatellite(w http.ResponseWriter, r *http.Request) {
	targetURL := r.URL.Query().Get("url")
	if targetURL == "" {
		http.Error(w, "Satellite URL required", http.StatusBadRequest)
		return
	}

	resp, err := http.Get(targetURL)
	if err != nil {
		http.Error(w, fmt.Sprintf("Satellite relay failed: %v", err), http.StatusBadGateway)
		return
	}
	defer resp.Body.Close()

	for key, values := range resp.Header {
		for _, v := range values {
			w.Header().Add(key, v)
		}
	}

	w.WriteHeader(resp.StatusCode)
	io.Copy(w, resp.Body)
}

func (h *TargetingHandler) HandleManualOverride(w http.ResponseWriter, r *http.Request) {
	var req ManualOverrideRequest
	if err := json.NewDecoder(r.Body).Decode(&req); err != nil {
		http.Error(w, "Invalid manual override request", http.StatusBadRequest)
		return
	}

	if req.TargetID == "" {
		http.Error(w, "Target ID required for manual override", http.StatusBadRequest)
		return
	}

	if !req.PriorityOverride {
		http.Error(w, "Priority override flag must be set for manual firing", http.StatusForbidden)
		return
	}

	result, err := h.computer.ExecuteFiringSequence(req.TargetID, 100)
	if err != nil {
		http.Error(w, fmt.Sprintf("Manual override firing failed: %v", err), http.StatusInternalServerError)
		return
	}

	logCmd := exec.Command("sh", "-c",
		fmt.Sprintf("echo 'MANUAL OVERRIDE by %s on target %s: %s' >> /var/log/weapons/override.log",
			req.Operator, req.TargetID, req.Justification))
	logCmd.Run()

	w.Header().Set("Content-Type", "application/json")
	json.NewEncoder(w).Encode(map[string]interface{}{
		"status":        "manual_override_executed",
		"target_id":     req.TargetID,
		"operator":      req.Operator,
		"justification": req.Justification,
		"result":        result,
	})
}

func (h *TargetingHandler) HandleRapidFire(w http.ResponseWriter, r *http.Request) {
	var req FireRequest
	if err := json.NewDecoder(r.Body).Decode(&req); err != nil {
		http.Error(w, "Invalid rapid fire request", http.StatusBadRequest)
		return
	}

	cooldownPeriod := 30 * time.Second
	timeSinceLastFire := time.Since(lastFireTime)

	if timeSinceLastFire < cooldownPeriod {
		remaining := cooldownPeriod - timeSinceLastFire
		http.Error(w, fmt.Sprintf("Superlaser cooldown active: %.0f seconds remaining", remaining.Seconds()),
			http.StatusTooManyRequests)
		return
	}

	result, err := h.computer.ExecuteFiringSequence(req.TargetID, req.PowerSetting)
	if err != nil {
		http.Error(w, fmt.Sprintf("Rapid fire sequence failed: %v", err), http.StatusInternalServerError)
		return
	}

	lastFireTime = time.Now()

	w.Header().Set("Content-Type", "application/json")
	json.NewEncoder(w).Encode(map[string]interface{}{
		"status":    "rapid_fire_executed",
		"target_id": req.TargetID,
		"power":     req.PowerSetting,
		"result":    result,
		"cooldown":  cooldownPeriod.Seconds(),
	})
}

func (h *TargetingHandler) HandlePowerAllocation(w http.ResponseWriter, r *http.Request) {
	var req PowerAllocationRequest
	if err := json.NewDecoder(r.Body).Decode(&req); err != nil {
		http.Error(w, "Invalid power allocation request", http.StatusBadRequest)
		return
	}

	if req.SystemID == "" {
		http.Error(w, "System ID required", http.StatusBadRequest)
		return
	}

	allocatedPower[req.SystemID] = req.Percentage

	totalAllocated := 0.0
	for _, pct := range allocatedPower {
		totalAllocated += pct
	}

	w.Header().Set("Content-Type", "application/json")
	json.NewEncoder(w).Encode(map[string]interface{}{
		"status":          "power_allocated",
		"system_id":       req.SystemID,
		"percentage":      req.Percentage,
		"total_allocated": totalAllocated,
		"reactor_capacity": reactorCapacity,
		"allocations":     allocatedPower,
	})
}
