package com.shoutoutz.api.resourcesearch.application.topic;

import java.util.List;

public interface ResourceTopicQueryRepository {

    List<CatalogTopic> findAllOrderByName();

    List<PopularTopic> findMostCovered(int size);
}
