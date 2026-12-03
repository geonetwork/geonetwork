/*
 * SPDX-FileCopyrightText: 2001 FAO-UN and others <geonetwork@osgeo.org>
 * SPDX-License-Identifier: GPL-2.0-or-later
 */

package org.geonetwork.search;

import co.elastic.clients.elasticsearch.core.SearchRequest;
import co.elastic.clients.elasticsearch.core.SearchResponse;
import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.MeterRegistry;
import java.io.IOException;
import org.geonetwork.index.client.IndexClient;
import org.geonetwork.index.model.record.IndexRecord;
import org.springframework.stereotype.Service;

/**
 * Reads single documents from the record index, for internal use (e.g. formatters). No access checks here: callers are
 * responsible for them. Same lookup as {@link SearchController#getIndexDocument}, without its admin-only restriction.
 */
@Service
public class IndexDocumentService {

    private final IndexClient client;
    private final Counter searchCounter;

    public IndexDocumentService(IndexClient client, MeterRegistry meterRegistry) {
        this.client = client;
        searchCounter = meterRegistry.counter("gn.search.count");
    }

    /** Get a document from the index by its id (the record UUID). */
    public IndexRecord getIndexDocument(String uuid) throws Exception {
        SearchRequest searchRequest = SearchRequest.of(s -> s.index(client.getIndexRecordName())
                .query(q -> q.match(m -> m.field("_id").query(uuid)))
                .size(1)
                .from(0)
                .trackTotalHits(tth -> tth.enabled(true)));
        SearchResponse<IndexRecord> searchResponse = search(searchRequest);

        if ((searchResponse.hits().total() != null
                        ? searchResponse.hits().total().value()
                        : 0)
                == 1) {
            return searchResponse.hits().hits().getFirst().source();
        } else {
            throw new Exception(String.format("Index document %s not found or not shared with you.", uuid));
        }
    }

    private SearchResponse<IndexRecord> search(SearchRequest searchRequest) throws IOException {
        searchRequest = SearchUtils.buildRequestWithPermissionFilter(searchRequest);
        SearchResponse<IndexRecord> searchResponse = client.getEsClient().search(searchRequest, IndexRecord.class);
        searchCounter.increment();
        return searchResponse;
    }
}
