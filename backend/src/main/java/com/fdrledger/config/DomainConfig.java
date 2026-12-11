package com.fdrledger.config;

import com.fdrledger.domain.service.CanonicalJsonService;
import com.fdrledger.domain.service.DiscrepancyEngine;
import com.fdrledger.domain.service.LifecycleStateMachine;
import com.fdrledger.domain.service.UploadValidator;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.web.client.RestClient;

@Configuration
public class DomainConfig {

    @Bean
    public CanonicalJsonService canonicalJsonService() {
        return new CanonicalJsonService();
    }

    @Bean
    public LifecycleStateMachine lifecycleStateMachine() {
        return new LifecycleStateMachine();
    }

    @Bean
    public DiscrepancyEngine discrepancyEngine() {
        return new DiscrepancyEngine();
    }

    @Bean
    public UploadValidator uploadValidator() {
        return new UploadValidator();
    }

    @Bean
    public RestClient extractorRestClient(AppProperties properties) {
        SimpleClientHttpRequestFactory factory = new SimpleClientHttpRequestFactory();
        factory.setConnectTimeout(properties.extractor().timeoutMs());
        factory.setReadTimeout(properties.extractor().timeoutMs());
        return RestClient.builder()
                .baseUrl(properties.extractor().baseUrl())
                .requestFactory(factory)
                .build();
    }
}
