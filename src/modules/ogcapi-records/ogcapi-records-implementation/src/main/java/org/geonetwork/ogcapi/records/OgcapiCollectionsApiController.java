/*
 * SPDX-FileCopyrightText: 2001 FAO-UN and others <geonetwork@osgeo.org>
 * SPDX-License-Identifier: GPL-2.0-or-later
 */
package org.geonetwork.ogcapi.records;

import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.enums.ParameterIn;
import java.math.BigDecimal;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;
import lombok.*;
import org.geonetwork.application.ctrlreturntypes.RequestMediaTypeAndProfileBuilder;
import org.geonetwork.application.ctrlreturntypes.UriHelper;
import org.geonetwork.ogcapi.controllerexceptions.InvalidParameterException;
import org.geonetwork.ogcapi.ctrlreturntypes.OgcApiCollectionResponse;
import org.geonetwork.ogcapi.ctrlreturntypes.OgcApiRecordsCollectionsResponse;
import org.geonetwork.ogcapi.ctrlreturntypes.OgcApiRecordsMultiRecordResponse;
import org.geonetwork.ogcapi.ctrlreturntypes.OgcApiRecordsSingleRecordResponse;
import org.geonetwork.ogcapi.records.generated.CollectionsApi;
import org.geonetwork.ogcapi.records.generated.model.*;
import org.geonetwork.ogcapi.service.configuration.OgcApiLinkConfiguration;
import org.geonetwork.ogcapi.service.facets.FacetsJsonService;
import org.geonetwork.ogcapi.service.facets.FacetsResponseInjector;
import org.geonetwork.ogcapi.service.formatter.SitemapCollectionMessageWriter;
import org.geonetwork.ogcapi.service.ogcapi.OgcApiItemsApi;
import org.geonetwork.ogcapi.service.queryables.QueryablesService;
import org.geonetwork.ogcapi.service.querybuilder.QueryBuilder;
import org.geonetwork.ogcapi.service.sortables.SortablesService;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestMethod;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.context.request.NativeWebRequest;
import org.springframework.web.util.UriUtils;

/**
 * implements the /collections and /collections/{collectionID} endpoints implements the
 * /collections/{collectionID}/items and /collections/{collectionID}/items/{itemid} endpoints
 */
@RestController
@RequestMapping("${geonetwork.openapi-records.links.base-path:/ogcapi-records}")
public class OgcapiCollectionsApiController implements CollectionsApi {

    private final NativeWebRequest request;
    private final OgcApiItemsApi itemsApi;
    private final QueryablesService queryablesService;
    private final QueryBuilder queryBuilder;
    private final FacetsJsonService facetsService;
    private final SortablesService sortablesService;

    private final FacetsResponseInjector facetsInjector;

    private final RequestMediaTypeAndProfileBuilder requestMediaTypeAndProfileBuilder;

    private final OgcApiLinkConfiguration linkConfiguration;

    @Autowired
    public OgcapiCollectionsApiController(
            NativeWebRequest request,
            OgcApiItemsApi itemsApi,
            QueryablesService queryablesService,
            QueryBuilder queryBuilder,
            FacetsJsonService facetsService,
            SortablesService sortablesService,
            FacetsResponseInjector facetsInjector,
            RequestMediaTypeAndProfileBuilder requestMediaTypeAndProfileBuilder,
            OgcApiLinkConfiguration linkConfiguration) {
        this.request = request;
        this.itemsApi = itemsApi;
        this.queryablesService = queryablesService;
        this.queryBuilder = queryBuilder;
        this.facetsService = facetsService;
        this.sortablesService = sortablesService;
        this.facetsInjector = facetsInjector;
        this.requestMediaTypeAndProfileBuilder = requestMediaTypeAndProfileBuilder;
        this.linkConfiguration = linkConfiguration;
    }

    @Override
    @SneakyThrows
    @PreAuthorize("permitAll")
    public ResponseEntity<?> describeCollection(String catalogId) {
        //        var result = collectionsApi.describeCollection(catalogId);
        var requestInfo = requestMediaTypeAndProfileBuilder.build(request, OgcApiCollectionResponse.class);
        var jsonUri = UriHelper.createUri(
                linkConfiguration.getOgcApiRecordsBaseUrl(), "collections/" + catalogId, Map.of("f", "json"));

        var result = new OgcApiCollectionResponse(catalogId, requestInfo, jsonUri);
        return new ResponseEntity<>(result, HttpStatusCode.valueOf(200));
    }

    @Override
    @SneakyThrows
    @RequestMapping(
            method = RequestMethod.GET,
            value = CollectionsApi.PATH_GET_COLLECTIONS,
            produces = {"application/json", "text/html", "*/*"})
    @PreAuthorize("permitAll")
    public ResponseEntity<?> getCollections() {
        var requestInfo = requestMediaTypeAndProfileBuilder.build(request, OgcApiRecordsCollectionsResponse.class);
        var jsonUri =
                UriHelper.createUri(linkConfiguration.getOgcApiRecordsBaseUrl(), "collections", Map.of("f", "json"));

        var result = new OgcApiRecordsCollectionsResponse(requestInfo, jsonUri);
        return new ResponseEntity<>(result, HttpStatusCode.valueOf(200));
    }

    @Override
    @SneakyThrows
    @RequestMapping(
            method = RequestMethod.GET,
            value = "/collections/{catalogId}/items/{recordId}",
            produces = {"application/geo+json", "text/html", "application/json", "*/*"})
    @PreAuthorize("permitAll")
    public ResponseEntity<?> getRecord(String catalogId, String recordId, List<String> profile) {

        var indexRecord = itemsApi.getRecord(catalogId, recordId);
        var requestInfo = requestMediaTypeAndProfileBuilder.build(request, OgcApiRecordsSingleRecordResponse.class);
        var jsonUri = UriHelper.createUri(
                linkConfiguration.getOgcApiRecordsBaseUrl(),
                "collections/" + catalogId + "/items/" + recordId,
                Map.of("f", "geojson"));

        var response = new OgcApiRecordsSingleRecordResponse(catalogId, recordId, indexRecord, requestInfo, jsonUri);
        return new ResponseEntity<OgcApiRecordsSingleRecordResponse>(response, HttpStatusCode.valueOf(200));
    }

    @Override
    @SneakyThrows
    @RequestMapping(
            method = RequestMethod.GET,
            value = "/collections/{catalogId}/items",
            produces = {"application/geo+json", "application/rss+xml", "text/html", "application/json", "*/*"})
    @PreAuthorize("permitAll")
    public ResponseEntity<?> getRecords(
            String catalogId,
            List<BigDecimal> bbox,
            String datetime,
            Integer limit,
            Integer offset,
            List<String> q,
            List<String> type,
            List<String> externalIds,
            List<String> ids,
            List<String> sortby,
            String filter,
            String filterLang,
            String filterCrs,
            List<String> profile,
            List<String> advancedFacets) {
        var query = queryBuilder.buildFromRequest(
                catalogId,
                bbox,
                datetime,
                limit,
                offset,
                type,
                q,
                ids,
                externalIds,
                sortby,
                filter,
                filterLang,
                filterCrs,
                request.getParameterMap(),
                advancedFacets);

        var requestInfo = requestMediaTypeAndProfileBuilder.build(request, OgcApiRecordsMultiRecordResponse.class);

        var records = itemsApi.getRecordsFromElastic(query);

        var facetInfo = facetsInjector.getFacets(records, query.getAdvancedFacets());
        var totalNumHits = records.hits().total().value();
        var indexRecords = records.hits().hits().stream().map(x -> x.source()).toList();

        var result = new OgcApiRecordsMultiRecordResponse();
        result.setFacetInfo(facetInfo);
        result.setCatalogId(catalogId);
        result.setTotalHits(totalNumHits);
        result.setRecordsCount(indexRecords.size());
        result.setUserQuery(query);
        result.setRequestMediaTypeAndProfile(requestInfo);

        var jsonUri = UriHelper.createUri(
                linkConfiguration.getOgcApiRecordsBaseUrl(),
                "collections/" + catalogId + "/items",
                Map.of("f", "json"));
        result.setJsonLink(jsonUri);

        var items = indexRecords.stream()
                .map(ir -> new OgcApiRecordsSingleRecordResponse(
                        catalogId,
                        ir.getUuid(),
                        ir,
                        requestInfo,
                        URI.create(linkConfiguration.getOgcApiRecordsBaseUrl())
                                .resolve(UriUtils.encodePath(
                                        "/collections/" + catalogId + "/items/" + ir.getUuid() + "?f=geojson",
                                        StandardCharsets.UTF_8))))
                .toList();
        result.setRecords(items);

        return new ResponseEntity<OgcApiRecordsMultiRecordResponse>(result, HttpStatusCode.valueOf(200));
    }

    /**
     * /collections/{catalogId}/items?f=sitemap
     *
     * <p>Not part of getRecords() because the generated API only accepts limit >= 1, and here limit=-1 is used to get
     * all the records.
     */
    @SneakyThrows
    @RequestMapping(
            method = RequestMethod.GET,
            value = "/collections/{catalogId}/items",
            produces = SitemapCollectionMessageWriter.SITEMAP_MEDIA_TYPE_VALUE)
    @PreAuthorize("permitAll")
    public ResponseEntity<OgcApiRecordsMultiRecordResponse> getRecordsSitemap(
            @PathVariable("catalogId") String catalogId,
            @RequestParam(value = "bbox", required = false) List<BigDecimal> bbox,
            @RequestParam(value = "datetime", required = false) String datetime,
            @Parameter(description = "Number of records, or -1 for all records (up to 50000).")
                    @RequestParam(value = "limit", required = false, defaultValue = "10")
                    Integer limit,
            @RequestParam(value = "offset", required = false, defaultValue = "0") Integer offset,
            @RequestParam(value = "q", required = false) List<String> q,
            @RequestParam(value = "type", required = false) List<String> type,
            @RequestParam(value = "externalIds", required = false) List<String> externalIds,
            @RequestParam(value = "ids", required = false) List<String> ids,
            @RequestParam(value = "sortby", required = false) List<String> sortby,
            @RequestParam(value = "filter", required = false) String filter,
            @RequestParam(value = "filter-lang", required = false, defaultValue = "cql2-text") String filterLang,
            @RequestParam(value = "filter-crs", required = false) String filterCrs) {
        if (limit != -1 && limit < 1) {
            throw new InvalidParameterException("limit must be -1 (all records) or a positive number.");
        }
        if (offset < 0) {
            throw new InvalidParameterException("offset must be 0 or a positive number.");
        }
        var maxRecords = limit == -1
                ? SitemapCollectionMessageWriter.MAX_URLS
                : Math.min(limit, SitemapCollectionMessageWriter.MAX_URLS);

        var query = queryBuilder.buildFromRequest(
                catalogId,
                bbox,
                datetime,
                maxRecords,
                offset,
                type,
                q,
                ids,
                externalIds,
                sortby,
                filter,
                filterLang,
                filterCrs,
                request.getParameterMap(),
                null);

        var indexRecords =
                itemsApi.getAllRecordsFromElastic(query, maxRecords, SitemapCollectionMessageWriter.INDEX_FIELDS);

        var result = new OgcApiRecordsMultiRecordResponse();
        result.setCatalogId(catalogId);
        result.setRecordsCount(indexRecords.size());
        result.setUserQuery(query);
        result.setRecords(indexRecords.stream()
                .map(ir -> new OgcApiRecordsSingleRecordResponse(catalogId, ir.getUuid(), ir, null, null))
                .toList());

        return new ResponseEntity<>(result, HttpStatusCode.valueOf(200));
    }

    @Override
    @PreAuthorize("permitAll")
    public ResponseEntity<OgcApiRecordsJsonSchemaDto> getQueryables(String catalogId) {
        var result = queryablesService.buildQueryables(catalogId);
        return new ResponseEntity<OgcApiRecordsJsonSchemaDto>(result, HttpStatusCode.valueOf(200));
    }

    @Override
    @PreAuthorize("permitAll")
    public ResponseEntity<OgcApiRecordsFacetsDto> getFacets(
            @Parameter(
                            name = "catalogId",
                            description = "local identifier of a catalog",
                            required = true,
                            in = ParameterIn.PATH)
                    @PathVariable("catalogId")
                    String catalogId) {
        var result = facetsService.buildFacets(catalogId);
        return new ResponseEntity<OgcApiRecordsFacetsDto>(result, HttpStatusCode.valueOf(200));
    }

    @Override
    @PreAuthorize("permitAll")
    public ResponseEntity<OgcApiRecordsJsonSchemaDto> getSortables(String catalogId) {
        var result = sortablesService.buildSortables(catalogId);
        return new ResponseEntity<OgcApiRecordsJsonSchemaDto>(result, HttpStatusCode.valueOf(200));
    }
}
