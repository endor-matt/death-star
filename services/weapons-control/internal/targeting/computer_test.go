package targeting

import (
	"strings"
	"testing"
)

func TestSuperlaserEngageCmdUsesArgvNotShell(t *testing.T) {
	targetID := "DS-TGT-01;not-a-shell"
	cmd := superlaserEngageCmd(targetID, 75, 1)

	if len(cmd.Args) == 0 {
		t.Fatal("expected command arguments")
	}
	if cmd.Args[0] == "sh" {
		t.Fatalf("superlaser-engage must not be invoked through a shell, got %q", cmd.Args)
	}
	for _, arg := range cmd.Args {
		if arg == "-c" {
			t.Fatalf("superlaser-engage must not be invoked through a shell, got %q", cmd.Args)
		}
		if strings.Contains(arg, "superlaser-engage --target") {
			t.Fatalf("target ID must not be interpolated into a single shell string, got %q", arg)
		}
	}

	foundTarget := false
	for _, arg := range cmd.Args {
		if arg == targetID {
			foundTarget = true
			break
		}
	}
	if !foundTarget {
		t.Fatalf("target ID must be passed as its own argument, got %q", cmd.Args)
	}
}

func TestExecuteFiringSequencePreservesTargetID(t *testing.T) {
	tc := NewTargetingComputer()
	targetID := "DS-TGT-01;not-a-shell"
	got, err := tc.ExecuteFiringSequence(targetID, 75)
	if err != nil {
		t.Fatalf("ExecuteFiringSequence returned error: %v", err)
	}
	if got == nil {
		t.Fatal("expected a firing result")
	}
	if got.TargetID != targetID {
		t.Fatalf("TargetID = %q, want %q", got.TargetID, targetID)
	}
	if got.PowerApplied != 75 {
		t.Fatalf("PowerApplied = %d, want 75", got.PowerApplied)
	}
}
