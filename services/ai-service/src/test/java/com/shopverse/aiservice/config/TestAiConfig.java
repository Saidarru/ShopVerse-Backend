package com.shopverse.aiservice.config;

import org.mockito.Mockito;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.document.Document;
import org.springframework.ai.embedding.Embedding;
import org.springframework.ai.embedding.EmbeddingModel;
import org.springframework.ai.embedding.EmbeddingRequest;
import org.springframework.ai.embedding.EmbeddingResponse;
import org.springframework.ai.vectorstore.SimpleVectorStore;
import org.springframework.ai.vectorstore.VectorStore;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;

import java.util.ArrayList;
import java.util.List;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/**
 * Test configuration providing mock ChatClient, mock EmbeddingModel, and in-memory
 * SimpleVectorStore to guarantee 100% offline, deterministic testing without contacting
 * external Google Gemini endpoints or requiring live Qdrant.
 */
@TestConfiguration
public class TestAiConfig {

    @Bean
    @Primary
    public ChatClient testChatClient() {
        ChatClient mockChatClient = mock(ChatClient.class);
        ChatClient.ChatClientRequestSpec requestSpec = mock(ChatClient.ChatClientRequestSpec.class);
        ChatClient.CallResponseSpec callSpec = mock(ChatClient.CallResponseSpec.class);

        when(mockChatClient.prompt()).thenReturn(requestSpec);
        when(requestSpec.user(anyString())).thenReturn(requestSpec);
        when(requestSpec.system(anyString())).thenReturn(requestSpec);
        // Phase 3: Support multi-turn historical message passing in test mock
        when(requestSpec.messages(any(List.class))).thenReturn(requestSpec);
        // Phase 4: Support tool registration in test mock
        when(requestSpec.tools(any(Object[].class))).thenReturn(requestSpec);
        when(requestSpec.tools(any(Object.class))).thenReturn(requestSpec);
        when(requestSpec.call()).thenReturn(callSpec);
        when(callSpec.content()).thenReturn("Mocked ShopVerse AI assistant response.");

        return mockChatClient;
    }

    @Bean
    @Primary
    public EmbeddingModel testEmbeddingModel() {
        EmbeddingModel mockModel = mock(EmbeddingModel.class);
        when(mockModel.dimensions()).thenReturn(768);
        when(mockModel.embed(anyString())).thenReturn(new float[768]);
        when(mockModel.embed(any(Document.class))).thenReturn(new float[768]);
        when(mockModel.call(any(EmbeddingRequest.class))).thenAnswer(invocation -> {
            EmbeddingRequest req = invocation.getArgument(0);
            List<Embedding> embeddings = new ArrayList<>();
            for (int i = 0; i < req.getInstructions().size(); i++) {
                embeddings.add(new Embedding(new float[768], i));
            }
            return new EmbeddingResponse(embeddings);
        });
        return mockModel;
    }

    @Bean
    @Primary
    public VectorStore testVectorStore(EmbeddingModel testEmbeddingModel) {
        return SimpleVectorStore.builder(testEmbeddingModel).build();
    }

    @Bean
    @Primary
    public io.qdrant.client.QdrantClient testQdrantClient() {
        return Mockito.mock(io.qdrant.client.QdrantClient.class);
    }
}
