package com.shoutoutz.api.resourcesearch.infrastructure.pgvector;

import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Configuration;

@Configuration
@EnableConfigurationProperties(ResourceSearchProperties.class)
public class ResourceSearchConfiguration {
}
