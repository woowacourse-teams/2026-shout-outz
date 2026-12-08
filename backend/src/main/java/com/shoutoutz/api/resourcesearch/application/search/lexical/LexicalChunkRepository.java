package com.shoutoutz.api.resourcesearch.application.search.lexical;

import java.util.List;

public interface LexicalChunkRepository {

    List<LexicalChunk> findLexicalChunks(String modelId);
}
