package com.hospital.assistant.capstone1.config;

import org.springframework.ai.document.Document;
import org.springframework.ai.embedding.Embedding;
import org.springframework.ai.embedding.EmbeddingModel;
import org.springframework.ai.embedding.EmbeddingRequest;
import org.springframework.ai.embedding.EmbeddingResponse;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Primary;
import org.springframework.context.annotation.Profile;
import org.springframework.http.MediaType;
import org.springframework.web.client.RestClient;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

@Configuration
@Profile("prod")
public class GeminiEmbeddingConfig {

    @Bean
    @Primary
    public EmbeddingModel geminiNativeEmbeddingModel(
            @Value("${CLOUD_AI_API_KEY}") String apiKey,
            @Value("${CLOUD_EMBEDDING_MODEL:gemini-embedding-001}") String model
    ) {
        RestClient restClient = RestClient.builder()
                .baseUrl("https://generativelanguage.googleapis.com/v1beta")
                .build();

        return new EmbeddingModel() {
            @Override
            public EmbeddingResponse call(EmbeddingRequest request) {
                List<String> texts = request.getInstructions();
                List<Embedding> embeddings = new ArrayList<>();

                for (int i = 0; i < texts.size(); i++) {
                    Map<String, Object> body = Map.of(
                            "content", Map.of("parts", List.of(Map.of("text", texts.get(i)))),
                            "outputDimensionality", 768
                    );

                    Map<?, ?> response = restClient.post()
                            .uri("/models/{model}:embedContent?key={key}", model, apiKey)
                            .contentType(MediaType.APPLICATION_JSON)
                            .body(body)
                            .retrieve()
                            .body(Map.class);

                    Map<?, ?> embeddingObj = (Map<?, ?>) response.get("embedding");
                    List<?> rawValues = (List<?>) embeddingObj.get("values");

                    float[] vector = new float[rawValues.size()];
                    for (int j = 0; j < rawValues.size(); j++) {
                        vector[j] = ((Number) rawValues.get(j)).floatValue();
                    }
                    embeddings.add(new Embedding(vector, i));
                }

                return new EmbeddingResponse(embeddings);
            }

            @Override
            public float[] embed(Document document) {
                return call(new EmbeddingRequest(List.of(document.getText()), null))
                        .getResult()
                        .getOutput();
            }
        };
    }
}