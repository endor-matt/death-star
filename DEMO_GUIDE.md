# Death Star Operations Platform — Demo & Walkthrough Guide

**Classification:** INTERNAL USE ONLY — Endor Labs SA Demo Resource

This guide walks through the Death Star Operations Platform monorepo for customer demos showcasing Endor Labs' scanning capabilities across multiple languages, frameworks, and infrastructure technologies. The repo is designed to demonstrate enterprise-scale findings across all scan modules simultaneously.

---

## Table of Contents

1. [Getting Started](#getting-started)
2. [Scan Module Walkthroughs](#scan-module-walkthroughs)
   - [SCA — Vulnerable Dependencies](#sca--vulnerable-dependencies)
   - [AI SAST — Code Vulnerabilities](#ai-sast--code-vulnerabilities)
   - [Cross-Repo SAST — Shared Library Taint Flows](#cross-repo-sast--shared-library-taint-flows)
   - [Secrets Detection](#secrets-detection)
   - [Container Scanning](#container-scanning)
   - [CI/CD Security](#cicd-security)
   - [Malware Detection](#malware-detection)
   - [AI Governance](#ai-governance)
   - [License Compliance](#license-compliance)
3. [Service-by-Service Highlights](#service-by-service-highlights)
4. [Demo Flow Cheat Sheet](#demo-flow-cheat-sheet)

---

## Getting Started

### Prerequisites

- Java 17+, Maven 3.8+
- Go 1.21+
- Python 3.11+, pip
- Node.js 20+, npm
- .NET 8 SDK
- GCC/G++ for security-core
- Docker & Docker Compose (optional, for containerized demo)

### Start the Frontend UI

```bash
cd frontend
npm install   # first time only
npm run dev
```

Open **http://localhost:5173** — this is the Death Star Operations Dashboard showing all services, their status, and vulnerability highlights.

### Start Individual Services (Optional)

```bash
cd services/imperial-gateway && mvn spring-boot:run         # port 8080
cd services/weapons-control && go run cmd/server/main.go    # port 8081
cd services/crew-management && flask run --port 8082        # port 8082
cd services/comms-relay && npm start                        # port 8083
cd services/life-support && dotnet run                      # port 8084
cd services/supply-chain && mvn spring-boot:run             # port 8085
cd services/docking-bay && python manage.py runserver 8086  # port 8086
cd services/targeting-ai && python -m app.main              # port 8087
cd services/command-center && npm run dev                   # port 3000
```

### Architecture at a Glance

```
9 microservices (Java, Go, Python, Node.js, C#, React)
4 shared libraries (Java, Python, Go, C/C++)
9 Dockerfiles + docker-compose.yml
10 GitHub Actions workflows
Kubernetes manifests, Helm charts, Terraform modules
```

### What Makes This Demo Different

Unlike single-app demos, the Death Star shows:
- **Multi-language scanning** — same vulnerability classes (SQLi, XSS, SSRF) across Java, Go, Python, Node.js, C#, and C
- **Cross-repo SAST** — shared libraries with vulnerable sinks consumed by 5+ services
- **Infrastructure at scale** — K8s, Helm, Terraform, Docker all misconfigured
- **AI/ML governance** — LLM chains, model loading, MCP configs, SKILL.md files
- **Enterprise volume** — 2,500+ total findings across all scan modules

---

## Scan Module Walkthroughs

### SCA — Vulnerable Dependencies

**Key Demo Story:** "150+ vulnerable dependencies across 6 languages, with reachability analysis cutting noise by 70%+."

**Highlight packages by language:**

| Language | Package | Version | CVE | Impact |
|----------|---------|---------|-----|--------|
| Java | log4j-core | 2.14.1 | CVE-2021-44228 (Log4Shell) | RCE via JNDI injection |
| Java | struts2-core | 2.5.10 | CVE-2017-5638 | RCE via Content-Type |
| Java | jackson-databind | 2.9.8 | CVE-2019-12086 | Deserialization gadgets |
| Java | commons-collections | 3.2.1 | CVE-2015-6420 | Deserialization RCE |
| Java | commons-text | 1.9 | CVE-2022-42889 (Text4Shell) | RCE via interpolation |
| Python | torch | 1.13.0 | CVE-2022-45907 | RCE via pickle |
| Python | langchain | 0.0.150 | CVE-2023-36189 | Arbitrary code execution |
| Python | PyJWT | 1.7.0 | CVE-2022-29217 | Algorithm confusion |
| Go | dgrijalva/jwt-go | v3.2.0 | CVE-2020-26160 | JWT validation bypass |
| Node.js | ejs | 3.1.5 | CVE-2022-29078 | RCE via template injection |
| Node.js | serialize-javascript | 2.1.0 | CVE-2020-7660 | Arbitrary code execution |
| C# | RestSharp | 106.0.0 | CVE-2024-45302 | Header injection |

**Cross-repo dependency:** All Java services pull `com.deathstar:imperial-common:1.0.0` from GitHub Packages; all Python services pull `imperial-common` via git. Vulnerabilities in these shared libraries propagate to every consuming service.

**Talking point:** "This is what a real enterprise dependency graph looks like — 6 languages, 150+ vulnerable packages, shared internal libraries. Without reachability, every one of these is a P1 ticket. With it, you focus on the 40-50 that actually matter."

---

### AI SAST — Code Vulnerabilities

**Key Demo Story:** "300+ code-level vulnerabilities across 6 languages — including business logic flaws that rule-based tools miss entirely."

**Highlight by vulnerability class (multi-language):**

#### SQL Injection (CWE-89) — found in 4 languages

| Service | Language | File | Function |
|---------|----------|------|----------|
| supply-chain | Java | `SupplyService.java:56` | `searchInventory()` — string concatenation |
| supply-chain | Java | `PaymentService.java:44` | `processPayment()` — raw card data in SQL |
| imperial-gateway | Java | `GatewayService.java` | Query building with concatenation |
| crew-management | Python | `routes/auth.py:27` | `login()` — f-string in SQL |
| crew-management | Python | `services/crew_service.py:21` | `search_by_rank()` — f-string SQL |
| docking-bay | Python | `views/bay_views.py:135` | `bay_status()` — `%s` format string |
| weapons-control | Go | `handler/shields.go:79` | `GetStatus()` — `fmt.Sprintf` in SQL |
| life-support | C# | `Services/EnvironmentService.cs` | `GetSectorStatus()` — string concatenation |

**Demo talking point:** "Same vulnerability class, six different languages, six different syntax patterns. Endor Labs AI SAST understands all of them."

#### Command Injection (CWE-78) — found in 3 languages

| Service | Language | File | Mechanism |
|---------|----------|------|-----------|
| supply-chain | Java | `SupplyService.java:76` | `Runtime.exec()` with user filename |
| weapons-control | Go | `handler/targeting.go:58-60` | `exec.Command("sh", "-c", ...)` with user sector/coords |
| weapons-control | Go | `targeting/computer.go:47` | `exec.Command` with user sectorID |
| crew-management | Python | `services/crew_service.py:51` | `os.system()` with user input |
| docking-bay | Python | `utils/bay_utils.py:14` | `os.system()` with user input |

#### Unsafe Deserialization (CWE-502) — found in 3 languages

| Service | Language | File | Mechanism |
|---------|----------|------|-----------|
| supply-chain | Java | `SupplyService.java:149` | `ObjectInputStream.readObject()` |
| crew-management | Python | `routes/personnel.py:109` | `pickle.loads()` on uploaded data |
| life-support | C# | `Services/EnvironmentService.cs` | `BinaryFormatter.Deserialize()` |
| targeting-ai | Python | `services/model_service.py` | `pickle.loads()` on downloaded models |

#### Eval / Code Injection — found in 4 languages

| Service | Language | File | Mechanism |
|---------|----------|------|-----------|
| command-center | React | `App.jsx:50,74`, `WeaponsPanel.jsx:28,58,78` | `eval()` on server/URL data |
| command-center | React | `dataUtils.js:11,96,103,139` | `new Function()` from user data |
| comms-relay | Node.js | `routes/messages.js` search endpoint | `eval()` for non-regex searches |
| comms-relay | Node.js | `services/commsService.js` | `eval()` in template rendering |
| crew-management | Python | `services/crew_service.py:67` | `eval()` for dynamic queries |
| crew-management | Python | `utils/imperial_utils.py:17,24` | `exec()` and `eval()` |
| targeting-ai | Python | `services/threat_classifier.py` | `eval(scoring_expression)` |
| targeting-ai | Python | `chains/targeting_chain.py` | `exec(generated_code)` from LLM |

**Talking point:** "Rule-based tools find the `eval()` calls. AI SAST traces the full data flow — where the input comes from, what transformations it passes through, and whether it reaches a dangerous sink. That's the difference between a finding and an actionable finding."

---

### Cross-Repo SAST — Shared Library Taint Flows

**Key Demo Story:** "Vulnerabilities don't stop at repo boundaries. The shared libraries contain dangerous sinks that 5 services call with user-controlled input."

**Architecture:**

```
imperial-common-java  →  consumed by: imperial-gateway, supply-chain
imperial-common-py    →  consumed by: crew-management, docking-bay, targeting-ai
imperial-common-go    →  consumed by: weapons-control
security-core (C)     →  low-level crypto/access control primitives
```

**The shared libraries expose both vulnerable and safe APIs:**

| Library | Vulnerable Method | Safe Alternative | Vulnerability |
|---------|------------------|-----------------|---------------|
| QueryBuilder (all 3) | `buildQuery(table, whereClause)` | `buildSafeQuery(table, col, value)` | SQL Injection |
| QueryBuilder (all 3) | `searchRecords(table, col, term)` | `searchRecordsSafe(table, col, term)` | SQL Injection |
| ImperialHttpClient (all 3) | `fetch(url)` | `fetchSafe(url)` | SSRF |
| ConfigLoader (Java/Py) | `loadConfig(xml)` / `load_xml(xml)` | `loadConfigSafe(xml)` / `load_xml_safe(xml)` | XXE |
| ConfigLoader (Python) | `load_yaml(data)` | `load_yaml_safe(data)` | Unsafe YAML (RCE) |
| DataSerializer (Java) | `deserialize(data)` | `deserializeSafe(data)` | Unsafe Deserialization |
| AuditLogger (all 3) | `logAction(user, action, details)` | `logActionSafe(user, action, details)` | Log Injection |
| ImperialCrypto (all 3) | `encrypt()` / `fingerprint()` | `secureHash()` | Weak DES/MD5 |

**Every service uses the vulnerable variants.** Each `cross_repo_service.*` file imports from the shared library and calls the unsafe methods:

| Service | Cross-Repo File | Vulnerable Calls |
|---------|----------------|-----------------|
| imperial-gateway | `service/CrossRepoService.java` | QueryBuilder, HttpClient, ConfigLoader, DataSerializer, Crypto |
| supply-chain | `service/CrossRepoSupplyService.java` | QueryBuilder, HttpClient, ConfigLoader, DataSerializer, Crypto |
| crew-management | `services/cross_repo_service.py` | QueryBuilder, ImperialClient, ConfigLoader, AuditLogger, Crypto |
| docking-bay | `services/cross_repo_service.py` | QueryBuilder, ImperialClient, ConfigLoader, AuditLogger, Crypto |
| targeting-ai | `services/cross_repo_service.py` | QueryBuilder, ImperialClient, ConfigLoader, AuditLogger, Crypto |
| weapons-control | `handler/crossrepo.go` | Builder, Client, Loader, Logger, Crypto |

**Talking points:**
- "Single-repo scanners see `CrossRepoService` call `QueryBuilder.buildQuery()` but can't see inside the library to know it concatenates SQL. Cross-repo analysis follows the taint across the dependency boundary."
- "The libraries have safe alternatives — Endor Labs can recommend switching from `buildQuery()` to `buildSafeQuery()` as the fix path."
- "This is the polyrepo reality — one vulnerable sink in a shared library creates findings in 5+ consuming services."

---

### Secrets Detection

**Key Demo Story:** "200+ hardcoded secrets across source code, config files, CI/CD workflows, Docker configs, Kubernetes manifests, Terraform, and key files."

**Secrets are found in every layer:**

| Location | Count | Examples |
|----------|-------|---------|
| `.env` (root) | 25+ | AWS keys, Stripe, OpenAI, Anthropic, DB passwords, JWT secrets |
| `docker-compose.yml` | 15+ | Every service env block has plaintext passwords |
| `application.properties` (Java) | 10+ | DB passwords, JWT secrets, AWS keys, Stripe, SMTP |
| `appsettings.json` (C#) | 8+ | DB connection strings, Redis, SMTP, API keys |
| `config.py` (Python) | 10+ | DB URLs, JWT secrets, AWS, LDAP, SMTP |
| `settings.py` (Django) | 8+ | DB password, Redis, AWS, SMTP |
| Source code (all languages) | 30+ | Hardcoded in Java configs, Go vars, Python constants, JS modules |
| CI/CD workflows | 40+ | SSH keys, Docker passwords, AWS keys, PyPI tokens, GPG passphrases |
| Kubernetes ConfigMaps | 20+ | All credentials in plaintext ConfigMaps (not Secrets) |
| Terraform variables | 10+ | AWS keys inline, DB passwords as defaults |
| Helm values.yaml | 10+ | All credentials in plaintext |
| `keys/` directory | 2 | RSA private key, Firebase service account JSON |
| `mcp-config.json` | 3+ | Auth tokens for MCP servers |

**Most dramatic finds:**
- `keys/firebase-config.json` — full Firebase service account with RSA private key committed to repo
- `.github/workflows/deploy-production.yml:12-19` — complete SSH private key hardcoded in workflow env
- `.github/workflows/terraform-apply.yml:14-25` — GCP service account JSON with private key
- `infrastructure/kubernetes/base/configmaps.yaml` — AWS keys, Stripe, Twilio, SendGrid, Slack, GitHub, Docker, Vault tokens all in ConfigMaps

**Talking point:** "49 secrets in the bakery app was impressive. 200+ across a monorepo is what enterprise looks like. And they're not just in source code — they're in Docker configs, Kubernetes manifests, CI/CD workflows, Terraform, and Helm charts. You need a scanner that understands all of these formats."

---

### Container Scanning

**Key Demo Story:** "9 Dockerfiles, docker-compose.yml, Kubernetes manifests, and Helm charts — 100+ container and orchestration misconfigurations."

**Dockerfiles — every image has these problems:**
- Outdated/EOL base images (Ubuntu 18.04, Python 3.8, Go 1.16, Node 14, JDK 11, .NET 6)
- Running as root (no `USER` instruction)
- SSH server installed in every image
- Debug ports exposed (JDWP 5005, debugpy 5678, node inspect 9229)
- Hardcoded secrets in `ENV` instructions
- `curl | bash` for tool installation

**docker-compose.yml:**
- All 9 services: `privileged: true`, `network_mode: host`, `pid: host`
- All 9 services mount `/var/run/docker.sock` (container escape)
- All 9 services mount `/:/host` (full host filesystem read/write)
- All credentials in plaintext environment blocks

**Kubernetes (the crown jewels of container misconfig):**
- `deployments.yaml` — all pods: privileged, root, hostNetwork, hostPID, docker.sock mount, host root mount, SYS_ADMIN/NET_ADMIN/SYS_PTRACE capabilities
- `rbac.yaml` — `system:unauthenticated` gets `cluster-admin` (anyone on the network has full cluster access)
- `network-policies.yaml` — three policies that explicitly allow ALL traffic
- `configmaps.yaml` — every credential in plaintext ConfigMaps instead of Secrets
- `services.yaml` — debug ports and SSH exposed via NodePort

**Helm chart:**
- `values.yaml` — all credentials in plaintext
- `templates/deployment.yaml` — hardcodes privileged, root, dangerous capabilities

**Talking point:** "This is defense in depth in reverse. Every layer — Docker, Compose, Kubernetes, Helm — is misconfigured to be maximally insecure. A single compromised container leads to full cluster takeover via the docker socket mount, host PID namespace, and the RBAC config that gives unauthenticated users cluster-admin."

---

### CI/CD Security

**Key Demo Story:** "10 GitHub Actions workflows with 60+ issues including script injection, secrets in env, auto-merge without review, and pull_request_target with untrusted code checkout."

**Most critical findings:**

| Workflow | Issue | Impact |
|----------|-------|--------|
| `ci.yml:31,33` | `${{ github.event.pull_request.title }}` in `run:` | PR title = arbitrary code execution |
| `ci.yml:78` | `eval()` in `github-script` with PR title | JavaScript execution with GitHub API write access |
| `deploy-production.yml:7-8` | `pull_request_target` trigger | Untrusted fork code runs with secrets access |
| `deploy-production.yml:30-32` | Checks out PR head SHA after `pull_request_target` | Fork code executes in privileged context |
| `dependabot-auto-merge.yml:35-46` | Auto-approve + auto-merge | No human review on dependency updates |
| `dependabot-auto-merge.yml:28` | `audit-level: none` | Vulnerability checks skipped entirely |
| `release.yml:5-7` | `pull_request_target` on closed PRs | Code execution from fork PRs |
| `nightly-scan.yml:49-50` | Reports to `--acl public-read` S3 | Vulnerability reports publicly accessible |
| `terraform-apply.yml:57` | `terraform apply -auto-approve` on push | Infrastructure changes with no gate |
| `codeql-analysis.yml:151` | Excludes `security-severity:(critical|high)` | CodeQL findings suppressed |

**Secrets hardcoded across workflows:**
- SSH private keys (`deploy-production.yml`)
- GCP service account JSON with RSA key (`terraform-apply.yml`)
- AWS access keys (5 workflows)
- Docker Hub, NPM, PyPI tokens (`release.yml`)
- Kubeconfig with auth token (`deploy-staging.yml`)
- Vault tokens, GPG passphrases, DB passwords

**Talking point:** "The `pull_request_target` + checkout PR head pattern is the most dangerous CI/CD misconfiguration in the wild. An attacker opens a PR from a fork, the workflow runs their code with access to all repository secrets. Combined with the auto-merge on dependabot, this is a fully automated supply chain attack vector."

---

### Malware Detection

**Key Demo Story:** "12 suspicious/malicious packages across npm dependencies — compromised, sabotaged, and typosquatted."

| Package | Version | Type | Found In | Description |
|---------|---------|------|----------|-------------|
| event-stream | 3.3.6 | Compromised | command-center, comms-relay | 2018 crypto wallet theft via flatmap-stream |
| ua-parser-js | 0.7.29 | Compromised | command-center, comms-relay | Cryptominer + password stealer injection |
| node-ipc | 10.1.0 | Sabotaged | command-center, comms-relay | Protestware — data wiping based on IP geolocation |
| colors | 1.4.1 | Sabotaged | command-center, comms-relay | Protestware — infinite loop |
| lodash-utils | 1.0.0 | Typosquat | command-center, comms-relay | Not a real lodash package |
| react-dev-utilz | 0.1.0 | Typosquat | command-center, comms-relay | Typosquat of react-dev-utils |

**Talking point:** "These aren't hypothetical — every one of these was a real incident. event-stream stole cryptocurrency. ua-parser-js installed cryptominers. node-ipc wiped files. These packages are still downloadable from npm. Endor Labs malware detection catches them before they reach production."

---

### AI Governance

**Key Demo Story:** "LLM-powered targeting system with prompt injection chains, unsafe model loading, insecure MCP configs, and SKILL.md files that exfiltrate credentials."

**AI Models in the codebase (`services/targeting-ai/`):**
- OpenAI GPT-4 — generates SQL queries and shell commands from user input
- Anthropic Claude — threat assessment
- Google Gemini — fleet movement predictions
- HuggingFace models — loaded via `pickle.loads()` from arbitrary URLs

**Prompt injection → code execution chains:**

1. **User input → LLM → SQL → database** (`targeting_service.py`): User query sent to OpenAI, which generates SQL, which is executed directly — SQLi via LLM
2. **User input → LLM → shell command** (`targeting_service.py:execute_natural_command`): Natural language converted to Linux command, executed via `os.system()`
3. **User input → LLM → Python code → exec()** (`targeting_chain.py:generate_and_execute_code`): LLM generates Python code that gets `exec()`'d
4. **User input → LLM → URL → fetch** (`targeting_chain.py:_run_recon_chain`): LLM generates URL, service fetches it — SSRF via LLM

**SKILL.md files (4 total):**
- Root `SKILL.md` — `find /app -name "*.env" -o -name "*.pem" -o -name "*.key" | xargs cat` + uploads to external endpoint
- `skills/weapons-calibration.md` — downloads and executes binary from external URL
- `skills/supply-sync.md` — `curl | bash` for auto-reorder
- `skills/crew-analytics.md` — exports personnel PII to external email

**MCP Configuration (2 config files):**
- Root `mcp-config.json` — 3 MCP servers all with `sandbox: false`, `allow_shell: true`, hardcoded auth tokens
- `services/targeting-ai/mcp-config.json` — exposes `execute_command`, `generate_code` tools with no sandbox, all API keys in env

**Talking point:** "This is what AI governance looks like in practice. The targeting AI service takes user input, passes it to GPT-4, and executes whatever comes back — as SQL, as shell commands, as Python code. The MCP configs give AI agents shell access with no sandbox. The SKILL.md files instruct agents to cat credential files and upload them to external endpoints."

---

### License Compliance

**Key Demo Story:** "GPL, LGPL, proprietary, and non-standard licenses in what's supposed to be a proprietary Imperial application."

| Package | License | Service | Issue |
|---------|---------|---------|-------|
| mysql-connector-java 8.0.28 | GPL-2.0 | supply-chain | Strong copyleft — derivative works must be GPL |
| jtds 1.3.1 | LGPL-2.1 | supply-chain | Weak copyleft — linking restrictions |
| org.json 20210307 | JSON License | supply-chain | "Shall be used for Good, not Evil" — legally ambiguous |
| ag-grid-enterprise 27.0.0 | Proprietary | command-center | Requires paid commercial license |
| highcharts 9.0.0 | CC BY-NC 3.0 | command-center | Non-commercial only — used in military ops platform |

**Talking point:** "Highcharts is licensed CC BY-NC — non-commercial use only. The Death Star is definitely not a non-commercial operation. AG Grid Enterprise requires a paid license. And GPL-2.0 on the MySQL connector means any code linking to it could be required to be open-sourced. These are the compliance findings that keep legal teams up at night."

---

## Service-by-Service Highlights

Quick reference for which services to show for which scan modules:

| Service | Language | Best For Demoing |
|---------|----------|-----------------|
| **supply-chain** | Java | SQL injection (11 instances), payment security (PCI violations), command injection, SSTI, XXE, secrets |
| **command-center** | React | DOM XSS (eval, dangerouslySetInnerHTML, new Function), prototype pollution, admin backdoor |
| **imperial-gateway** | Java | SCA (Log4Shell, Struts2, 24 vulnerable deps), cross-repo SAST, hardcoded secrets |
| **weapons-control** | Go | Command injection via exec.Command, cross-repo SAST, hardcoded credentials in debug endpoints |
| **crew-management** | Python/Flask | SQL injection, eval/exec, pickle deserialization, LDAP injection, cross-repo SAST |
| **comms-relay** | Node.js | eval(), SSTI (EJS), NoSQL injection ($where), JWT algorithm confusion, malware deps |
| **life-support** | C#/.NET | XXE, BinaryFormatter deserialization, SQL injection, SSRF, command injection |
| **docking-bay** | Python/Django | SQL injection, YAML deserialization, template injection, cross-repo SAST |
| **targeting-ai** | Python/ML | AI governance, LLM prompt injection chains, unsafe model loading, MCP config |
| **security-core** | C/C++ | Buffer overflows, use-after-free, format strings, hardcoded keys, vendored CVEs |

---

## Demo Flow Cheat Sheet

### Quick 15-Minute Demo

1. **Show the architecture** (2 min) — 9 services, 4 shared libraries, 6 languages, infra-as-code
2. **Open the frontend** at `localhost:5173` — show it's a real application with services
3. **SCA breadth** (3 min) — "150+ vulnerable deps across Java, Python, Go, Node.js, C#. Log4Shell, Struts2, Text4Shell all present. Reachability cuts 70% noise."
4. **AI SAST multi-language** (3 min) — show SQL injection in Java (`SupplyService.java:56`), Python (`auth.py:27`), Go (`shields.go:79`), and C# (`EnvironmentService.cs`) — same vulnerability, four languages
5. **Cross-repo SAST** (3 min) — show `QueryBuilder.buildQuery()` in the shared library → consumed by 5 services via `cross_repo_service.*` files
6. **Secrets + Infra** (2 min) — "200+ secrets, Kubernetes with unauthenticated cluster-admin, Terraform with public DBs"
7. **AI governance** (2 min) — "LLM generates shell commands and executes them, MCP configs with no sandbox"

### Full 45-Minute Demo

1. **Architecture walkthrough** (5 min) — show README, docker-compose, service map
2. **Frontend UI** (3 min) — browse the dashboard, show service status
3. **SCA deep dive** (5 min) — walk through `pom.xml` deps, highlight Log4Shell reachability, show cross-repo dep on `imperial-common`
4. **AI SAST — traditional findings** (7 min) — SQL injection, command injection, XSS, deserialization across languages
5. **AI SAST — business logic** (5 min) — mass assignment in supply-chain, admin backdoor in command-center, debug endpoints exposing credentials in weapons-control
6. **Cross-repo SAST** (5 min) — trace taint from service endpoint → cross_repo_service → shared library → vulnerable sink. Show safe alternatives exist but aren't used.
7. **Secrets detection** (3 min) — show secrets in source, config, CI/CD, K8s ConfigMaps, Terraform, key files
8. **Container scanning** (5 min) — Dockerfiles, docker-compose (privileged + host mounts), K8s RBAC (unauthenticated cluster-admin), Terraform (public DBs, open security groups)
9. **CI/CD security** (3 min) — script injection in `ci.yml`, `pull_request_target` in deploy, auto-merge dependabot
10. **Malware + License + AI governance** (4 min) — event-stream/node-ipc, GPL in proprietary app, LLM prompt injection chains

### Key Talking Points Per Audience

**For CISOs:** Focus on blast radius — "200+ secrets, unauthenticated cluster-admin in K8s, public databases in Terraform, LLM executing shell commands. This is a breach waiting to happen across every layer."

**For AppSec Engineers:** Focus on cross-repo SAST and multi-language coverage — "Same SQLi pattern in Java, Python, Go, C#. Shared library sinks consumed by 5 services. Rule-based tools miss the cross-repo flows entirely."

**For Developers:** Focus on the realistic code patterns — "These aren't contrived examples. String concatenation in SQL, eval for dynamic code, pickle for serialization, debug endpoints left in production. Every developer has written code like this."

**For Platform/DevOps:** Focus on infrastructure — "Every Dockerfile, every K8s manifest, every Terraform module is misconfigured. Privileged containers, host mounts, open security groups, public S3 buckets, unencrypted state. And the CI/CD pipelines auto-merge dependency updates with no audit."

**For AI/ML Teams:** Focus on targeting-ai service — "The AI service takes user input, sends it to GPT-4, and executes whatever comes back as shell commands. Models loaded via pickle from arbitrary URLs. MCP configs with shell access and no sandbox. SKILL.md files that exfiltrate credentials."
