// Package cmd provides a root-level dependency anchor for the Death Star monorepo.
// This ensures all Go modules are discoverable by dependency scanners.
package cmd

import (
	// Imperial shared library
	_ "github.com/endor-matt/imperial-common-go/pkg/audit"
	_ "github.com/endor-matt/imperial-common-go/pkg/config"
	_ "github.com/endor-matt/imperial-common-go/pkg/crypto"
	_ "github.com/endor-matt/imperial-common-go/pkg/http"
	_ "github.com/endor-matt/imperial-common-go/pkg/query"

	// Weapons control service (exported packages only)
	_ "github.com/deathstar/weapons-control/pkg/laser"
	_ "github.com/deathstar/weapons-control/pkg/shield"
)
