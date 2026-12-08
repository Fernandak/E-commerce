# E-commerce architecture — DEC-013 / EC-10

This overview describes the **proposed consolidated candidate**, not the currently deployed system or the default branch. Reviewed implementation: [fd2de8ef33f56c66fd2135d2d38998f2e21e2c98](https://github.com/Fernandak/E-commerce/tree/fd2de8ef33f56c66fd2135d2d38998f2e21e2c98), PR #26. Java 17, Spring Boot 4.0.10, Spring Cloud 2025.1.5 and Springdoc 3.0.3. Six services; no external message broker, payment integration or production telemetry platform is asserted.

## Components and trust boundaries

```mermaid
flowchart LR
    C[Client] -->|HTTP / customer JWT| G[CloudGateway]
    G --> A[AuthServer]
    G --> U[UserAPI]
    G --> O[PedidoAPI]
    G --> P[ProdutoAPI]
    A -->|Account lookup| D1[(Account schema)]
    U --> D1
    O -->|Account and owner checks| U
    O -->|Dedicated stock-service JWT| P
    O --> D2[(Order schema / durable intent)]
    P --> D3[(Product schema / movement ledger)]
    O --- E[EurekaServer]
    U --- E
    A --- E
    P --- E
    G --- E
```

Database nodes denote logical data ownership; the disposable integration fixture shares the Auth/User account schema and uses a migrated Order/Product fixture. They do not assert distinct physical servers or a production topology. Eureka is discovery, not a security boundary.

| Service | Responsibility |
|---|---|
| CloudGateway | Route requests and verify customer tokens; only token issuance and account registration are public. |
| AuthServer | Authenticate active accounts and issue signed customer JWT with stable persisted identity. |
| UserAPI | Account/address operations; enforce ownership and avoid returning credentials. |
| PedidoAPI | Validate customer/active-account identity, price orders, persist intent, orchestrate stock reservations, cancellation and compensation; opt-in recovery. |
| ProdutoAPI | Catalog reads and independently authorized internal stock operations; conditional decrement and durable movement ledger. |
| EurekaServer | Service registration and discovery. |

Customer and stock-service signing keys are separate; only PedidoAPI and ProdutoAPI share the stock key. Gateway checks do not replace downstream checks. Customer tokens cannot invoke stock mutation. External access to the error route remains denied; MVC internal error dispatch is allowed to preserve intended HTTP errors. Production TLS, network isolation, discovery integrity and secret provisioning are separate deployment requirements. See [security configuration](security-configuration.md), [stable identity](stable-token-identity.md), [stock boundary](stock-service-boundary.md) and [security integration](security-integration.md). Earlier documents describe their historical stages; the later candidate supersedes explicitly resolved limitations.

## Order consistency (ADR summary)

```mermaid
sequenceDiagram
    participant C as Customer
    participant G as Gateway
    participant O as PedidoAPI
    participant U as UserAPI
    participant P as ProdutoAPI
    C->>G: Create order with Idempotency-Key
    G->>O: Authenticated request
    O->>U: Active account check
    O->>P: Catalog lookup
    O->>O: Commit intent and stable movement IDs
    O->>P: Reserve using movement ID
    alt All reservations acknowledged
        O->>O: Mark awaiting payment
        O-->>C: Order result (through Gateway)
    else Rejected or uncertain outcome
        O->>O: Commit compensating intent
        O->>P: Release original movement IDs
        O->>O: Persist terminal or retryable state
        O-->>C: Failure result (through Gateway)
    end
```

**Decision:** use local transactions, persisted order intent and idempotent stock ledger rather than pretending remote calls are one atomic transaction. Owner-scoped request key plus canonical fingerprint rejects changed replay. Conditional updates prevent negative stock, and release tombstones prevent delayed re-reservation. Amounts use BigDecimal / DECIMAL(19,2), rejecting excess precision instead of silently rounding.

Alternatives considered at architectural level: a single database transaction would not cover independent HTTP calls; introducing a broker/outbox would add infrastructure and still require idempotent consumers; blind retry risks duplicate effects. The selected approach preserves the existing synchronous service topology. It does not promise exactly-once network delivery, unlimited throughput, or atomicity across services. Bounded recovery compensates abandoned reservation intents and resumes prior reversal intents; disabled by default until the owner approves the policy. Legacy orders lacking durable keys require separate reconciliation. Detailed decisions: [durable workflow](durable-order-workflow.md), [stock idempotency](stock-idempotency.md), [compensation](stock-compensation.md), [money](decimal-order-values.md), [recovery](order-recovery.md).

## Reproducible evidence

Review PR #26 and its exact head, then use the repository's workflow definitions rather than production services. On an isolated compatible Linux runner with Java 17, verified Maven 3.9.9 and Docker for database exercises, reproduce the workflow setup, including clean environment, Maven Central resolution and isolated execution. The workflow definitions are the authoritative commands and environment parameters:

| Workflow | Entry point | Evidence at reviewed implementation SHA |
|---|---|---|
| Java | `.github/workflows/java-ci.yml` / `.ci/verify-java.sh` (matrix arguments from YAML) | [124/124, six jobs](https://github.com/Fernandak/E-commerce/actions/runs/47945940271) |
| Full stack | `.github/workflows/full-stack-e2e.yml` / `bash .ci/verify-full-stack.sh` | [HTTP, SQL invariants and recovery](https://github.com/Fernandak/E-commerce/actions/runs/47945940363) |
| MySQL JPA | `.github/workflows/mysql-jpa.yml` / `bash .ci/verify-mysql-jpa.sh` | [2/2 real repository tests](https://github.com/Fernandak/E-commerce/actions/runs/47945940283) |
| MySQL migration | `.github/workflows/mysql-migration.yml` / `bash .ci/verify-mysql-migration.sh` | [14/14 scenarios](https://github.com/Fernandak/E-commerce/actions/runs/47945940399) |
| Dependencies | `.github/workflows/dependency-audit.yml` | [Earlier modernization SHA 0e6888d](https://github.com/Fernandak/E-commerce/actions/runs/47935978309); not a new scan at the reviewed implementation SHA |

Use synthetic data and keys only, pinned disposable MySQL 8.4.8, and no production endpoints. Do not run migration scripts on an existing database without independently reviewed preflight, backup/restore and owner authorization. The E2E exercises actual packaged applications, discovery and Feign, and verifies balances independently in MySQL. Recovery is a seeded persisted-state simulation, not an actual process-kill experiment. See [E2E](full-stack-e2e.md), [migration](mysql-migration.md), [JPA](mysql-jpa-validation.md), [dependency inventory](security/dependency-inventory.md).

## Residual risks / explicit non-goals

- Historical schema/data incompatibilities, backup/restore and reconciliation require real-data planning under separate authorization.
- Human-controlled key rotation if prior material was active; existing tokens require coordinated migration. No rewriting Git history.
- Recovery worker policy approval, authenticated metric collection, alert thresholds and load/fault-injection tests before operational activation. Fixed-cardinality counters reset on restart and are not accounting data.
- Production transport security, workload identity, network policy, administrative catalog provisioning and operational access controls require separate review.
- Dependency inventory excludes build plugins, JDK, OS and shaded internals; repeat advisories as they evolve. A green audit execution alone does not establish absence of vulnerabilities.
- No production readiness, deployment, merge or issue closure asserted. Intermediate PRs must not be applied a second time.
