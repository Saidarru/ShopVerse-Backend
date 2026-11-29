package com.shopverse.aiservice.model;

public enum DocumentSource {
    PRODUCT,
    POLICY,
    FAQ,
    // Phase 5 Stabilization: Administrator-managed custom knowledge documents (txt, md, json)
    CUSTOM_DOCUMENT
}
