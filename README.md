# E-commerce

A Java microservices portfolio project exploring secure service boundaries, durable order workflows and stock consistency.

[Português](#português) · [English](#english) · [Architecture / Arquitetura](docs/architecture.md)

> **Review candidate / Candidato em revisão — DEC-013:** the implementation described below is the proposed stack in PR #26, not a production deployment. / A implementação descrita abaixo é a proposta do PR #26, não uma implantação em produção.

## Português

O projeto reúne seis microsserviços Java: CloudGateway, EurekaServer, AuthServer, UserAPI, ProdutoAPI e PedidoAPI. O candidato utiliza Java 17, Spring Boot 4 e Spring Cloud, com MySQL para validação de persistência em ambiente descartável.

- Autenticação e autorização em múltiplas camadas, com identidade de serviço separada para operações de estoque.
- Fluxo de pedido persistente, idempotência, compensação de estoque e valores monetários exatos com `BigDecimal`.
- Recuperação autônoma opcional, desativada por padrão, e métricas agregadas sem identificadores de clientes.
- Testes isolados dos seis serviços, integração HTTP e verificação independente de invariantes SQL.

Para reproduzir as validações, consulte os workflows e scripts indicados na [arquitetura](docs/architecture.md#reproducible-evidence). Use exclusivamente dados sintéticos; não aplique migrações a bases existentes sem revisão e autorização.

## English

The project combines six Java microservices: CloudGateway, EurekaServer, AuthServer, UserAPI, ProdutoAPI and PedidoAPI. The candidate uses Java 17, Spring Boot 4 and Spring Cloud, with disposable MySQL persistence validation.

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

## Documentation / Documentação

- [Architecture and decision summary](docs/architecture.md)
- [Security configuration](docs/security-configuration.md)
- [Durable order workflow](docs/durable-order-workflow.md)
- [Order recovery](docs/order-recovery.md)
- [Full-stack integration](docs/full-stack-e2e.md)
- [Database migration](docs/mysql-migration.md)
- [Dependency inventory](docs/security/dependency-inventory.md)

Earlier documents describe historical implementation stages; consult the architecture overview for the consolidated candidate and residual risks. Production transport, real-data migration, operational alerts, load testing, human-controlled secret rotation and owner approval remain separate gates. No deployment or production-readiness claim is made.
