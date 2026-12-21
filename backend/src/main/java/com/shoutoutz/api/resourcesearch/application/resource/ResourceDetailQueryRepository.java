package com.shoutoutz.api.resourcesearch.application.resource;

import java.util.Optional;

public interface ResourceDetailQueryRepository {

    Optional<ResourceDetail> findById(long resourceId);
}
