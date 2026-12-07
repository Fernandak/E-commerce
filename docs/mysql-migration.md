# EC-05 — Explicit MySQL migration (V001)

DEC-013; refs #3/#4, stacked on PR #19 at 88ab6434715d2714c023e2289cc39be4d743b800. No automatic application or deployment. Proposed MySQL 8.4 contract, manual operator-run versioned SQL rather than unsafe automatic baseline. The actual production schema is unknown.

## Historical dump is not a valid baseline

Only DDL in the repository's historical dump (userapi/src/main/resources/scripts/Dump20230418.sql) was examined for these three tables, not historical INSERT data. It declares composite pedido PK (id_pedido,id_usuario), detalhes_pedido PK on id_pedido rather than id_detalhes_pedido, INT IDs, and amounts DECIMAL(10,0) / DECIMAL(65,0). Do not convert/reassign identities, reconstruct cents or fabricate stock history. V001 deliberately refuses that shape. The dump must not be restored to a test environment. Use sanitized synthetic fixtures and obtain a separately approved schema/data reconciliation plan for any actual database.

## Rehearsal and gates

1. Confirm MySQL version, schema ownership, physical names, all writers (including AuthServer/UserAPI if sharing the database), PK/FK/indexes, defaults and checks. Block concurrent writers throughout backup, migration, reconciliation and rollout. For production, require separate approval tied to exact SHA and actual schema.
2. Create a verified encrypted backup and rehearse restore in an isolated sanitized copy; never expose real data to CI. Run 00_preflight.sql read-only. Review all results and metadata; aggregate checks must be zero. Existing stock/price checks require explicit reviewed migration/drop before V001; do not infer constraint names. Historical rounding losses cannot be recovered by increasing scale. Currency/rounding policy and product minimum price need business confirmation.
3. V001 targets an existing *compatible* InnoDB schema with single signed BIGINT primary keys, identity generators, compatible amount/stock fields and reconciled totals. Run mysql in noninteractive batch mode, never --force, with selected database and strict SQL mode. A guard procedure validates assumptions before table DDL. If a guard fails, it may leave ec_v001_guard; inspect and remove it only after review. MySQL DDL implicitly commits, so any mid-migration failure is a stop-and-reconcile event, not a transaction rollback. Never blindly rerun or run with --force. Restore verified backup or apply a specifically reviewed forward fix. Record SQL hash, operator, version, pre/post aggregate evidence and outcome in migration/change record. No automatic baseline or automatic migration.
4. Verify DECIMAL(19,2), constraints/indexes, existing counts and amounts, and ledger operations. Legacy orders keep NULL request/stock keys: no automatic stock reversal. New order states 6–9 and request/operation keys require coordinated rollout. PedidoAPI/ProdutoAPI Hibernate ddl-auto=validate and SQL logging disabled; other JPA services still require review. No claim of full database bootstrap from empty or production schema compatibility.
5. CI uses a fresh synthetic MySQL container with no networking or published ports, and tests this versioned SQL against compatible/incompatible fixtures. This is migration/SQL verification, not six-service E2E or proof of the actual schema. MySQL on Sirius is unavailable. No real credential, real database or production schema accessed.

## Scope

No data migration of incompatible historical identities, no restoration of lost cents, no guessed ledger history, no automatic Flyway baseline. Separate review required for actual legacy data, application startup against MySQL and shared-schema ownership. Release remains blocked pending combined PR integration, E2E, security and operator approval.

The guard also refuses modified monetary/stock columns with pre-existing defaults, comments, generated/other extra attributes, unsigned/zerofill flags or non-null order totals/subtotals. This prevents MODIFY COLUMN from silently discarding metadata or relaxing a NOT NULL constraint. Review and migrate those variants explicitly; the fixture deliberately covers a conflicting non-null/default declaration.
