package com.shopverse.aiservice.config;

import com.shopverse.aiservice.exception.AiExceptionClassifier;
import com.shopverse.aiservice.rag.embedding.TaskTypeAwareEmbeddingModel;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.ai.document.Document;
import org.springframework.ai.embedding.EmbeddingModel;
import org.springframework.ai.embedding.EmbeddingRequest;
import org.springframework.ai.embedding.EmbeddingResponse;

import java.net.SocketTimeoutException;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Verification test suite for Phase 7.3 Batch 7.3.3:
 * Provider-Independent AI Architecture, Model Switching, Qdrant Vector Protection,
 * Conditional Task-Type Options, and Provider-Neutral Error Normalization.
 */
class ProviderIndependentArchitectureTest {

    @Test
    @DisplayName("Should accept valid supported chat providers (gemini, openai, anthropic, mock)")
    void chatProperties_validProviders_accepted() {
        for (String provider : List.of("gemini", "openai", "anthropic", "mock")) {
            AiChatProperties props = new AiChatProperties();
            props.setProvider(provider);
            props.setModel("test-model");
            props.setApiKey("test-key");
            props.setRequireCredentials(true);

            assertThatCode(props::validate).doesNotThrowAnyException();
            assertThat(props.getProvider()).isEqualTo(provider);
        }
    }

    @Test
    @DisplayName("Should fail fast on unsupported AI chat provider")
    void chatProperties_unsupportedProvider_failsFast() {
        AiChatProperties props = new AiChatProperties();
        props.setProvider("unsupported_llm_provider");
        props.setApiKey("test-key");

        assertThatThrownBy(props::validate)
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("Unsupported AI chat provider: 'unsupported_llm_provider'")
                .hasMessageContaining("Supported providers are: gemini, openai, anthropic, mock");
    }

    @Test
    @DisplayName("Should fail fast on missing API credentials for active provider")
    void chatProperties_missingCredentials_failsFast() {
        AiChatProperties props = new AiChatProperties();
        props.setProvider("gemini");
        props.setApiKey("");
        props.setRequireCredentials(true);

        assertThatThrownBy(props::validate)
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("Missing API key for active AI chat provider 'gemini'");
    }

    @Test
    @DisplayName("Should allow empty API key for mock provider")
    void chatProperties_mockProvider_noCredentialsRequired() {
        AiChatProperties props = new AiChatProperties();
        props.setProvider("mock");
        props.setApiKey("");
        props.setRequireCredentials(true);

        assertThatCode(props::validate).doesNotThrowAnyException();
    }

    @Test
    @DisplayName("Should decouple chat and embedding providers with independent models")
    void independentChatAndEmbeddingProviders_supported() {
        AiChatProperties chatProps = new AiChatProperties();
        chatProps.setProvider("openai");
        chatProps.setModel("gpt-4o");
        chatProps.setApiKey("sk-test-key");
        chatProps.validate();

        AiEmbeddingProperties embeddingProps = new AiEmbeddingProperties();
        embeddingProps.setProvider("gemini");
        embeddingProps.setModel("gemini-embedding-001");
        embeddingProps.setDimensions(768);
        embeddingProps.setApiKey("test-key");
        embeddingProps.validate();

        assertThat(chatProps.getProvider()).isEqualTo("openai");
        assertThat(chatProps.getModel()).isEqualTo("gpt-4o");

        assertThat(embeddingProps.getProvider()).isEqualTo("gemini");
        assertThat(embeddingProps.getModel()).isEqualTo("gemini-embedding-001");
        assertThat(embeddingProps.getDimensions()).isEqualTo(768);
    }

    @Test
    @DisplayName("Should validate Qdrant compatibility when embedding dimensions match 768")
    void qdrantValidator_matchingDimensions_succeeds() {
        QdrantCollectionCompatibilityValidator validator =
                new QdrantCollectionCompatibilityValidator("shopverse-knowledge", 768);

        assertThatCode(validator::validate).doesNotThrowAnyException();
        assertThat(validator.getConfiguredDimensions()).isEqualTo(768);
        assertThat(validator.getCollectionName()).isEqualTo("shopverse-knowledge");
    }

    @Test
    @DisplayName("Should fail fast on embedding dimension mismatch to prevent collection corruption")
    void qdrantValidator_mismatchedDimensions_failsFast() {
        QdrantCollectionCompatibilityValidator validator =
                new QdrantCollectionCompatibilityValidator("shopverse-knowledge", 1536);

        assertThatThrownBy(validator::validate)
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("Embedding dimension mismatch: Qdrant collection 'shopverse-knowledge' requires 768 dimensions, but configured ai.embedding.dimensions is 1536")
                .hasMessageContaining("rejected to prevent vector corruption");
    }

    @Test
    @DisplayName("Changing chat model must not affect Qdrant embedding validation or trigger re-embedding")
    void changingChatModel_doesNotAffectQdrantValidator() {
        // Chat model switched to gemini-3.6-flash while embedding stays at 768
        AiChatProperties chatProps = new AiChatProperties();
        chatProps.setProvider("gemini");
        chatProps.setModel("gemini-3.6-flash");
        chatProps.setApiKey("key");
        chatProps.validate();

        QdrantCollectionCompatibilityValidator validator =
                new QdrantCollectionCompatibilityValidator("shopverse-knowledge", 768);

        assertThatCode(validator::validate).doesNotThrowAnyException();
    }

    @Test
    @DisplayName("TaskTypeAwareEmbeddingModel should bypass GoogleGenAiTextEmbeddingOptions when delegate is not Google GenAI")
    void taskTypeAwareEmbeddingModel_nonGoogleDelegate_usesStandardDelegation() {
        // Mock non-Google embedding model (e.g. OpenAI or generic test mock)
        EmbeddingModel nonGoogleModel = mock(EmbeddingModel.class);
        when(nonGoogleModel.dimensions()).thenReturn(768);
        when(nonGoogleModel.embed("What is the return window?")).thenReturn(new float[768]);
        Document doc = new Document("Return policy text");
        when(nonGoogleModel.embed(doc)).thenReturn(new float[768]);

        TaskTypeAwareEmbeddingModel decorator = new TaskTypeAwareEmbeddingModel(nonGoogleModel);

        assertThat(decorator.isGoogleGenAiDelegate()).isFalse();

        float[] queryEmbedding = decorator.embed("What is the return window?");
        assertThat(queryEmbedding).hasSize(768);
        verify(nonGoogleModel).embed("What is the return window?");

        float[] docEmbedding = decorator.embed(doc);
        assertThat(docEmbedding).hasSize(768);
        verify(nonGoogleModel).embed(doc);
    }

    @Test
    @DisplayName("AiExceptionClassifier should normalize errors with provider-neutral categories and logs")
    void exceptionClassifier_providerNeutralNormalization() {
        // 1. Quota error from OpenAI or Gemini
        RuntimeException quotaEx = new RuntimeException("429 Too Many Requests: insufficient_quota for request");
        AiExceptionClassifier.AiErrorInfo quotaInfo = AiExceptionClassifier.classify(quotaEx);
        assertThat(quotaInfo.errorType()).isEqualTo(AiExceptionClassifier.AiErrorType.DAILY_QUOTA_EXHAUSTED);
        assertThat(quotaInfo.userMessage()).contains("AI service usage limit has been reached");
        assertThat(quotaInfo.sanitizedLogMessage()).contains("AI Provider");

        // 2. RPM rate limit
        RuntimeException rpmEx = new RuntimeException("429 rate_limit_exceeded: requests_per_minute limit hit");
        AiExceptionClassifier.AiErrorInfo rpmInfo = AiExceptionClassifier.classify(rpmEx);
        assertThat(rpmInfo.errorType()).isEqualTo(AiExceptionClassifier.AiErrorType.RPM_RATE_LIMITED);
        assertThat(rpmInfo.userMessage()).contains("high traffic. Please try again in a few moments");
        assertThat(rpmInfo.sanitizedLogMessage()).contains("AI Provider RPM Rate Limited");

        // 3. Auth error
        RuntimeException authEx = new RuntimeException("401 Unauthorized: invalid_api_key provided");
        AiExceptionClassifier.AiErrorInfo authInfo = AiExceptionClassifier.classify(authEx);
        assertThat(authInfo.errorType()).isEqualTo(AiExceptionClassifier.AiErrorType.INVALID_API_KEY);
        assertThat(authInfo.userMessage()).contains("authentication configuration error");
        assertThat(authInfo.sanitizedLogMessage()).contains("AI Provider Authentication Failure");

        // 4. Model error
        RuntimeException modelEx = new RuntimeException("404 model_not_found: The model `gpt-unknown` does not exist");
        AiExceptionClassifier.AiErrorInfo modelInfo = AiExceptionClassifier.classify(modelEx);
        assertThat(modelInfo.errorType()).isEqualTo(AiExceptionClassifier.AiErrorType.INVALID_MODEL);
        assertThat(modelInfo.userMessage()).contains("Configured AI model is currently unavailable or unsupported");
        assertThat(modelInfo.sanitizedLogMessage()).contains("AI Provider Model Configuration Error");

        // 5. Network timeout
        RuntimeException timeoutEx = new RuntimeException("Client timed out", new SocketTimeoutException("connect timed out"));
        AiExceptionClassifier.AiErrorInfo timeoutInfo = AiExceptionClassifier.classify(timeoutEx);
        assertThat(timeoutInfo.errorType()).isEqualTo(AiExceptionClassifier.AiErrorType.NETWORK_TIMEOUT);
        assertThat(timeoutInfo.userMessage()).contains("response timed out");
        assertThat(timeoutInfo.sanitizedLogMessage()).contains("AI Provider Network Timeout");
    }
}
