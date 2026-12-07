# EC-05 — Decimal order values

DEC-013, refs #3. Stacked on PR #14 head f6c5dc0346e7ca31e89c1b7e9e17b6fa0531b3a9. No production deployment.

Order product projection, subtotal and total use BigDecimal, not floating point. Adopt proposed DECIMAL(19,2), nonnegative values, exact cents. Additional precision is rejected, not silently rounded. Trailing zeros accepted. Compute and validate every subtotal and aggregate before stock mutation. Existing JSON numeric representation retained; no claim of compatibility for Java consumers expecting Double. Unit pricing policy, taxes, discounts and currency rules require business review.

Existing DOUBLE columns must be audited against approved monetary rules before an explicit migration to DECIMAL(19,2); report historical rounding discrepancies, backup/restore and reconcile totals against lines. Do not rely on automatic Hibernate update or change existing data. H2 tests do not establish MySQL migration behavior. No release until stock reconciliation, durable order intent and combined integration checks.

Tests: exact arithmetic, cents/negative/null/overflow checks, decimal persistence and owner/status-conditioned cancellation on disposable H2. No real credentials or database.

The first H2 persistence run uncovered a pre-existing unbound named parameter in DetalhesPedidoRepository.findById. Remove the redundant native query override and use JpaRepository.findById. The exact amount round-trip test also covers this fix.
