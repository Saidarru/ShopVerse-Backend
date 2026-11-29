package com.shopverse.aiservice.client;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.shopverse.aiservice.client.dto.PagedProductResponseDto;
import com.shopverse.aiservice.client.dto.ProductCatalogSnapshot;
import com.shopverse.aiservice.client.dto.ProductSummaryDto;
import com.shopverse.aiservice.exception.ProductServiceClientException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;

import java.math.BigDecimal;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.method;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withStatus;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

class ProductServiceClientTest {

    private RestClient.Builder restClientBuilder;
    private MockRestServiceServer mockServer;
    private ProductServiceClient client;
    private final ObjectMapper objectMapper = new ObjectMapper();

    private static final String BASE_URL = "http://localhost:8082";

    @BeforeEach
    void setUp() {
        restClientBuilder = RestClient.builder();
        mockServer = MockRestServiceServer.bindTo(restClientBuilder).build();

        @SuppressWarnings("unchecked")
        ObjectProvider<RestClient.Builder> provider = mock(ObjectProvider.class);
        when(provider.getIfAvailable(org.mockito.ArgumentMatchers.any())).thenReturn(restClientBuilder);

        client = new ProductServiceClient(BASE_URL, provider);
    }

    @Test
    @DisplayName("Should fetch active products across multiple pages successfully")
    void fetchActiveProducts_success() throws Exception {
        ProductSummaryDto p1 = new ProductSummaryDto(1L, "Laptop", "Fast Laptop", "SKU-LAP", BigDecimal.valueOf(999), 10, "Computers", "ACTIVE", null);
        PagedProductResponseDto page0 = new PagedProductResponseDto(List.of(p1), 0, 50, 1, 1, true);

        mockServer.expect(requestTo("http://localhost:8082/api/v1/products?page=0&size=50&status=ACTIVE"))
                .andExpect(method(HttpMethod.GET))
                .andRespond(withSuccess(objectMapper.writeValueAsString(page0), MediaType.APPLICATION_JSON));

        ProductCatalogSnapshot snapshot = client.fetchActiveCatalogSnapshot(10, 50);

        assertThat(snapshot.complete()).isTrue();
        assertThat(snapshot.totalElements()).isEqualTo(1);
        assertThat(snapshot.products()).hasSize(1);
        assertThat(snapshot.products().get(0).name()).isEqualTo("Laptop");
        mockServer.verify();
    }

    @Test
    @DisplayName("Should return valid empty catalogue when Product Service has zero active products")
    void fetchActiveProducts_emptyCatalogue() throws Exception {
        PagedProductResponseDto emptyPage = new PagedProductResponseDto(List.of(), 0, 50, 0, 0, true);

        mockServer.expect(requestTo("http://localhost:8082/api/v1/products?page=0&size=50&status=ACTIVE"))
                .andExpect(method(HttpMethod.GET))
                .andRespond(withSuccess(objectMapper.writeValueAsString(emptyPage), MediaType.APPLICATION_JSON));

        ProductCatalogSnapshot snapshot = client.fetchActiveCatalogSnapshot(10, 50);

        assertThat(snapshot.complete()).isTrue();
        assertThat(snapshot.totalElements()).isEqualTo(0);
        assertThat(snapshot.products()).isEmpty();
        mockServer.verify();
    }

    @Test
    @DisplayName("Should throw ProductServiceClientException when Product Service returns HTTP 500 error")
    void fetchActiveProducts_httpError_throwsException() {
        mockServer.expect(requestTo("http://localhost:8082/api/v1/products?page=0&size=50&status=ACTIVE"))
                .andExpect(method(HttpMethod.GET))
                .andRespond(withStatus(HttpStatus.INTERNAL_SERVER_ERROR));

        assertThatThrownBy(() -> client.fetchActiveProducts(10, 50))
                .isInstanceOf(ProductServiceClientException.class)
                .hasMessageContaining("Failed to communicate with Product Service");

        mockServer.verify();
    }

    @Test
    @DisplayName("Should throw ProductServiceClientException when Product Service returns malformed JSON")
    void fetchActiveProducts_malformedResponse_throwsException() {
        mockServer.expect(requestTo("http://localhost:8082/api/v1/products?page=0&size=50&status=ACTIVE"))
                .andExpect(method(HttpMethod.GET))
                .andRespond(withSuccess("Not Valid JSON", MediaType.APPLICATION_JSON));

        assertThatThrownBy(() -> client.fetchActiveProducts(10, 50))
                .isInstanceOf(ProductServiceClientException.class);

        mockServer.verify();
    }

    @Test
    @DisplayName("Should correctly map 'page' and 'size' from Product Service envelope")
    void pagedResponseDto_mapsPageAndSizeCorrectly() throws Exception {
        String json = """
                {
                    "content": [],
                    "page": 2,
                    "size": 25,
                    "totalElements": 50,
                    "totalPages": 2,
                    "last": true
                }
                """;

        PagedProductResponseDto dto = objectMapper.readValue(json, PagedProductResponseDto.class);

        assertThat(dto.page()).isEqualTo(2);
        assertThat(dto.size()).isEqualTo(25);
        assertThat(dto.pageNumber()).isEqualTo(2);
        assertThat(dto.pageSize()).isEqualTo(25);
        assertThat(dto.totalElements()).isEqualTo(50);
        assertThat(dto.last()).isTrue();
    }

    @Test
    @DisplayName("searchProducts should query products with category and filter by query keywords")
    void searchProducts_filtersByKeywordsAndCategory() throws Exception {
        ProductSummaryDto p1 = new ProductSummaryDto(1L, "Sony WH-1000XM5", "Wireless noise cancelling", "SONY-WH-XM5",
                BigDecimal.valueOf(399.99), 15, "Audio", "ACTIVE", "2026-11-15T10:00:00");
        ProductSummaryDto p2 = new ProductSummaryDto(2L, "Bose QC45", "QuietComfort headphones", "BOSE-QC45",
                BigDecimal.valueOf(329.99), 8, "Audio", "ACTIVE", "2026-11-15T10:00:00");

        PagedProductResponseDto pageDto = new PagedProductResponseDto(List.of(p1, p2), 0, 10, 2L, 1, true);

        mockServer.expect(requestTo("http://localhost:8082/api/v1/products?page=0&size=10&status=ACTIVE&category=Audio"))
                .andExpect(method(HttpMethod.GET))
                .andRespond(withSuccess(objectMapper.writeValueAsString(pageDto), MediaType.APPLICATION_JSON));

        List<ProductSummaryDto> results = client.searchProducts("Sony", "Audio", 10);

        assertThat(results).hasSize(1);
        assertThat(results.get(0).name()).isEqualTo("Sony WH-1000XM5");
        mockServer.verify();
    }
}
