# External configuration — EC-01 / EC-04

Both authentication service and gateway require the same Base64-encoded 32-byte HS256 key in `ECOMMERCE_JWT_SECRET`. No fallback is shipped. Database-using services require `ECOMMERCE_DB_URL`, `ECOMMERCE_DB_USERNAME` and `ECOMMERCE_DB_PASSWORD`, supplied through environment or a secret manager; isolate service-specific environments if credentials differ. Use a TLS-enabled database URL in non-local environments.

Generate and provision real material only under the human operator's control. If any previously committed material was ever active, revoke/rotate it before use; historical Git objects are not modified by this PR. Existing tokens must be invalidated or clients must reauthenticate during coordinated key migration. Roll back code only with a safe external configuration, not by reactivating previously exposed material.

Gateway public routes are limited to POST /auth/token and POST /user/register. Other configured routes require a valid bearer token. Gateway token checks are not a substitute for downstream service authorization. Authorization policies, direct service access, integration and logging review remain follow-up work.

Tests use ephemeral in-memory synthetic keys and mocked HTTP exchanges; do not deploy or connect to actual services. Existing application context tests require separate isolated service fixtures and are not claimed as passing by unit tests alone.
