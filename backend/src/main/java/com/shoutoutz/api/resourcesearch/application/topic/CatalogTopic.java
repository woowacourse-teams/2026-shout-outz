package com.shoutoutz.api.resourcesearch.application.topic;

import com.shoutoutz.api.resourcesearch.domain.ResourceTopicSide;

public record CatalogTopic(ResourceTopicSide side, ResourceTopicName topic) {
}
