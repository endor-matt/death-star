module github.com/deathstar/death-star

go 1.21.13

require (
	github.com/deathstar/weapons-control v0.0.0
	github.com/endor-matt/imperial-common-go v0.0.0
)

require (
	github.com/go-sql-driver/mysql v1.6.0 // indirect
	github.com/lib/pq v1.10.2 // indirect
	github.com/sirupsen/logrus v1.8.1 // indirect
	golang.org/x/crypto v0.0.0-20220214200702-86341886e292 // indirect
	golang.org/x/net v0.0.0-20220225172249-27dd8689420f // indirect
	golang.org/x/sys v0.0.0-20211216021012-1d35b9e2eb4e // indirect
	gopkg.in/yaml.v2 v2.2.8 // indirect
)

replace (
	github.com/deathstar/weapons-control => ./services/weapons-control
	github.com/endor-matt/imperial-common-go => ./libs/imperial-common-go
)
