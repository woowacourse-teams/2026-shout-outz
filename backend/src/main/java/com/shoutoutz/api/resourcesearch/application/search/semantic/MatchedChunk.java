package com.shoutoutz.api.resourcesearch.application.search.semantic;

public record MatchedChunk(
        Long chunkId,
        String chunkKind,
        String text,
        double similarityScore
) {
}
