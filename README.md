# E-commerce

A Java microservices portfolio project exploring secure service boundaries, durable order workflows and stock consistency.

[Português](#português) · [English](#english) · [Architecture / Arquitetura](docs/architecture.md)

> **Integrated baseline / Baseline integrada — DEC-015:** PRs #26, #27 and #28 are merged into main at `3f7b9fe2625ebf1cfa5ae3ff8fda3d7ed6b219c9`. This is not a production deployment. / Os PRs #26, #27 e #28 foram integrados à main; não houve validação de implantação em produção.

## Português

O projeto reúne seis microsserviços Java: CloudGateway, EurekaServer, AuthServer, UserAPI, ProdutoAPI e PedidoAPI. A versão integrada utiliza Java 17, Spring Boot 4 e Spring Cloud, com MySQL para validação de persistência em ambiente descartável.

- Autenticação e autorização em múltiplas camadas, com identidade de serviço separada para operações de estoque.
- Fluxo de pedido persistente, idempotência, compensação de estoque e valores monetários exatos com `BigDecimal`.
- Recuperação autônoma opcional, desativada por padrão, e métricas agregadas sem identificadores de clientes.
- Testes isolados dos seis serviços, integração HTTP e verificação independente de invariantes SQL.

Para reproduzir as validações, consulte os workflows e scripts indicados na [arquitetura](docs/architecture.md#reproducible-evidence). Use exclusivamente dados sintéticos; não aplique migrações a bases existentes sem revisão e autorização.

## English

The project combines six Java microservices: CloudGateway, EurekaServer, AuthServer, UserAPI, ProdutoAPI and PedidoAPI. The integrated version uses Java 17, Spring Boot 4 and Spring Cloud, with disposable MySQL persistence validation.

- Layered authentication and authorization, with separate service identity for inventory operations.
- Durable order intent, idempotency, stock compensation and exact decimal money.
- Optional background recovery (disabled by default) and bounded-cardinality aggregate metrics.
- Isolated six-service tests, HTTP integration and independent SQL invariant checks.

To reproduce the validation, follow the workflows and scripts linked in the [architecture overview](docs/architecture.md#reproducible-evidence). Use synthetic data only; do not apply migrations to an existing database without review and authorization.

## Evidence / Evidências

Reviewed implementation SHA: [`fd2de8ef33f56c66fd2135d2d38998f2e21e2c98`](https://github.com/Fernandak/E-commerce/tree/fd2de8ef33f56c66fd2135d2d38998f2e21e2c98).

| Validation | Evidence |
| --- | --- |
| Java — 124 selected tests, zero failures/errors/skips | [CI run](https://github.com/Fernandak/E-commerce/actions/runs/47945940271) |
| Six packaged services, HTTP and SQL invariants | [Integration run](https://github.com/Fernandak/E-commerce/actions/runs/47945940363) |
| Real disposable MySQL JPA — 2 tests | [JPA run](https://github.com/Fernandak/E-commerce/actions/runs/47945940283) |
| Guarded MySQL migration — 14 scenarios | [Migration run](https://github.com/Fernandak/E-commerce/actions/runs/47945940399) |
| Maven OSV — 6 modules, 1,158 scoped coordinates, zero matches at PR #28 head | [Audit run](https://github.com/Fernandak/E-commerce/actions/runs/47952705555) |

The integrated main differs from the functional test head only in documentation and the dependency-audit trigger; no application or POM changes. These are candidate-SHA results, not a new post-merge test run. OSV coverage excludes build plugins, JDK, OS and shaded internals.

## Documentation / Documentação

- [Architecture and decision summary](docs/architecture.md)
- [Security configuration](docs/security-configuration.md)
- [Durable order workflow](docs/durable-order-workflow.md)
- [Order recovery](docs/order-recovery.md)
- [Full-stack integration](docs/full-stack-e2e.md)
- [Database migration](docs/mysql-migration.md)
- [Dependency inventory](docs/security/dependency-inventory.md)

Earlier documents describe historical implementation stages; consult the architecture overview for the integrated baseline and residual risks. Production transport, real-data migration, operational alerts, load testing, human-controlled secret rotation and owner approval remain separate gates. No deployment or production-readiness claim is made.
