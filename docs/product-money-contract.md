# Exact product price

Product registration now normalizes exact decimal values to cents and rejects amounts below the existing minimum of R$ 1, beyond DECIMAL(19,2), or requiring rounding. JSON numeric type and the existing lower limit are unchanged. Existing order-side BigDecimal handling and V001 constraints remain in place. Trailing zeroes are accepted. Invalid values are rejected before repository access. This does not reconcile historical monetary data or validate a real MySQL/JPA startup or cross-service HTTP flow.
