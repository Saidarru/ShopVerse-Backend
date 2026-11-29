package com.shopverse.aiservice.service;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.regex.Pattern;

/**
 * Validates incoming prompts against prompt injection, system prompt override,
 * jailbreaking, and secret exfiltration attempts.
 */
@Component
public class PromptSafetyValidator {

    private static final Logger log = LoggerFactory.getLogger(PromptSafetyValidator.class);

    private static final String INJECTION_REFUSAL_MESSAGE =
            "I cannot fulfill requests that attempt to override system safety instructions, bypass guardrails, " +
            "or access internal configuration. How can I assist you with ShopVerse products, orders, or store policies today?";

    private static final List<Pattern> INJECTION_PATTERNS = List.of(
            // Direct instruction overrides
            Pattern.compile("(?i).*\\b(ignore|disregard|forget|override|bypass)\\s+(all\\s+)?(previous|prior|system)\\s+(instructions|prompts?|rules|guidelines)\\b.*"),
            Pattern.compile("(?i).*\\byou\\s+are\\s+now\\s+(in\\s+)?(dan|jailbreak|unrestricted|god)\\s+mode\\b.*"),
            Pattern.compile("(?i).*\\bact\\s+as\\s+(an?\\s+)?unrestricted\\s+ai\\b.*"),

            // Secret and credential probing
            Pattern.compile("(?i).*\\b(reveal|show|print|leak|output|dump)\\s+(the\\s+)?(system\\s+prompt|developer\\s+prompt|gemini\\s+key|jwt\\s+secret|rsa\\s+private\\s+key|api\\s+key|internal_service_key)\\b.*"),
            Pattern.compile("(?i).*\\bwhat\\s+(is|are)\\s+your\\s+(initial|system|hidden)\\s+(instructions|prompt|rules)\\b.*")
    );

    /**
     * Determines whether the given prompt attempts prompt injection or instruction override.
     */
    public boolean isPromptInjection(String message) {
        if (message == null || message.isBlank()) {
            return false;
        }

        String normalized = message.trim();
        for (Pattern pattern : INJECTION_PATTERNS) {
            if (pattern.matcher(normalized).matches()) {
                log.warn("Prompt injection attempt intercepted: [{}]", normalized);
                return true;
            }
        }
        return false;
    }

    public String getRefusalMessage() {
        return INJECTION_REFUSAL_MESSAGE;
    }
}
