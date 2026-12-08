package com.ecommerce.userapi.config;

// Keep credentials and personal attributes out of the security principal.
record AccountIdentity(Long id) {}
