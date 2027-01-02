/*
 * SPDX-FileCopyrightText: 2001 FAO-UN and others <geonetwork@osgeo.org>
 * SPDX-License-Identifier: GPL-2.0-or-later
 */
package org.geonetwork.ogcapi.service.indexConvert;

import static org.apache.commons.lang3.StringUtils.isBlank;
import static org.geonetwork.ogcapi.service.indexConvert.ElasticIndex2Catalog.getLangString;

import java.math.BigDecimal;
import java.net.URI;
import java.net.URISyntaxException;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import org.geonetwork.domain.Metadata;
import org.geonetwork.domain.repository.MetadataRepository;
import org.geonetwork.index.model.record.IndexRecord;
import org.geonetwork.index.model.record.Link;
import org.geonetwork.index.model.record.Overview;
import org.geonetwork.ogcapi.records.generated.model.*;
import org.geonetwork.ogcapi.service.configuration.OgcApiRecordsOutputConfig;
import org.geonetwork.ogcapi.service.indexConvert.dynamic.DynamicPropertiesFacade;
import org.openapitools.jackson.nullable.JsonNullable;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

/** Converts an elastic JSON Index Record into an OGCAPI compliant GeoJSON record. */
@Component
public class OgcApiGeoJsonConverter {

    /** access to the DB metadata table */
    @Autowired
    MetadataRepository metadataRepository;

    @Autowired
    OgcApiRecordsOutputConfig ogcApiRecordsOutputConfig;

    @Autowired
    DynamicPropertiesFacade dynamicPropertiesFacade;

    @Autowired
    FormatMediaTypeResolver formatMediaTypeResolver;

    /**
     * builder to construct a polygon from a bounding box.
     *
     * @param bbox bounding box - xmin, ymin, xmax, ymax
     * @return GeoJsonPolygon with a rectangular polygon representing the bounding box.
     */
    public static OgcApiRecordsPolygonDto fromBBox(List<List<BigDecimal>> bbox) {
        var result = new OgcApiRecordsPolygonDto();

        List<List<List<BigDecimal>>> coords = new ArrayList<List<List<BigDecimal>>>();
        var coords_1 = new ArrayList<List<BigDecimal>>();
        coords.add(coords_1);
        var coords_2 = new ArrayList<BigDecimal>();
        // xmin, ymin
        coords_2.add(bbox.get(0).get(0));
        coords_2.add(bbox.get(0).get(1));
        coords_1.add(coords_2);

        // xmax, ymin
        coords_2 = new ArrayList<BigDecimal>();
        coords_2.add(bbox.get(0).get(2));
        coords_2.add(bbox.get(0).get(1));
        coords_1.add(coords_2);

        // xmax, ymax
        coords_2 = new ArrayList<BigDecimal>();
        coords_2.add(bbox.get(0).get(2));
        coords_2.add(bbox.get(0).get(3));
        coords_1.add(coords_2);

        // xmin, ymax
        coords_2 = new ArrayList<BigDecimal>();
        coords_2.add(bbox.get(0).get(0));
        coords_2.add(bbox.get(0).get(3));
        coords_1.add(coords_2);

        // xmin, ymin
        coords_2 = new ArrayList<BigDecimal>();
        coords_2.add(bbox.get(0).get(0));
        coords_2.add(bbox.get(0).get(1));
        coords_1.add(coords_2);

        result.setCoordinates(coords);
        return result;
    }

    /**
     * converts an IndexRecord (elastic Index Json Record) to a OgcApiGeoJsonRecord.
     *
     * @param elasticIndexJsonRecord IndexRecord from Elastic
     * @param iso3lang language (From request) - 3 letter iso lang value (i.e. 'eng')
     * @return converted to OgcApiGeoJsonRecord.
     */
    public OgcApiRecordsRecordGeoJSONDto convert(IndexRecord elasticIndexJsonRecord, String iso3lang) {

        var result = convertElasticIndexToGeoJson(elasticIndexJsonRecord, iso3lang);

        result.setConformsTo(new ArrayList<>());
        result.getConformsTo().add("http://www.opengis.net/spec/ogcapi-records-1/1.0/req/record-core");

        if (ogcApiRecordsOutputConfig.includeRawXML) {
            // Use the record UUID - metadataIdentifier is the ISO fileIdentifier
            // and can be empty for other standards (eg. dcat-ap).
            metadataRepository
                    .findOneByUuid(elasticIndexJsonRecord.getUuid())
                    .map(Metadata::getData)
                    .ifPresent(result::setMetadataRecordText);
        }
        if (ogcApiRecordsOutputConfig.includeElasticJson) {
            result.setGeoNetworkElasticIndexRecord(elasticIndexJsonRecord);
        }

        result.setType("Feature");
        result.getProperties().setType("unknown");
        if (elasticIndexJsonRecord.getResourceType() != null
                && !elasticIndexJsonRecord.getResourceType().isEmpty()) {
            result.getProperties()
                    .setType(elasticIndexJsonRecord.getResourceType().getFirst());
        }

        dynamicPropertiesFacade.injectFacetsIntoResponse(elasticIndexJsonRecord, iso3lang, result);

        return result;
    }

    /**
     * Converts an elastic index record to a geojson feature.
     *
     * @param elasticIndexJsonRecord elastic index record
     * @param iso3lang language (From request) - 3 letter iso lang value (i.e. 'eng')
     * @return geojson feature.
     */
    private OgcApiRecordsRecordGeoJSONDto convertElasticIndexToGeoJson(
            IndexRecord elasticIndexJsonRecord, String iso3lang) {

        var result = new OgcApiRecordsRecordGeoJSONDto();
        var properties = new OgcApiRecordsRecordGeoJSONPropertiesDto();

        var collectionInfo = ElasticIndex2Catalog.convertIndexRecordToOgcApiCatalog(elasticIndexJsonRecord, iso3lang);

        result.setId(elasticIndexJsonRecord.getUuid());
        properties
                .title(collectionInfo.getTitle())
                .description(collectionInfo.getDescription())
                .language(collectionInfo.getLanguage())
                .languages(collectionInfo.getLanguages())
                .created(collectionInfo.getCreated())
                .updated(collectionInfo.getUpdated())
                .type(collectionInfo.getType().toString())
                .keywords(collectionInfo.getKeywords())
                .themes(collectionInfo.getThemes())
                .resourceLanguages(collectionInfo.getResourceLanguages())
                .contacts(collectionInfo.getContacts())
                .license(collectionInfo.getLicense())
                .rights(collectionInfo.getRights());

        if (collectionInfo.getExtent() != null
                && collectionInfo.getExtent().getSpatial() != null
                && collectionInfo.getExtent().getSpatial().getBbox() != null
                && !collectionInfo.getExtent().getSpatial().getBbox().isEmpty()) {

            var bbox = fromBBox(collectionInfo.getExtent().getSpatial().getBbox());
            result.setGeometry(JsonNullable.of(bbox));
        } else {
            result.setGeometry(null); // explicitly set this or there will be problems during jackson serialization
        }

        if (collectionInfo.getExtent() != null
                && collectionInfo.getExtent().getTemporal() != null
                && collectionInfo.getExtent().getTemporal().getInterval() != null
                && !collectionInfo.getExtent().getTemporal().getInterval().isEmpty()) {
            var time = new OgcApiRecordsTimeDto();
            List<OffsetDateTime> temporalInterval =
                    collectionInfo.getExtent().getTemporal().getInterval().getFirst();
            if (!temporalInterval.isEmpty()) {
                var interval = temporalInterval.stream()
                        .filter(Objects::nonNull)
                        .map(OffsetDateTime::toString)
                        .toList();
                time.setInterval(interval);
                result.setTime(JsonNullable.of(time));
            }
        }

        var thumbnails = convertThumbnails(elasticIndexJsonRecord.getOverview(), iso3lang);
        if (!thumbnails.isEmpty()) {
            properties.setThumbnails(thumbnails);
        }

        var formats = convertFormats(elasticIndexJsonRecord.getFormats(), formatMediaTypeResolver);
        if (!formats.isEmpty()) {
            properties.setFormats(formats);
        }

        result.setProperties(properties);

        convertLinks(elasticIndexJsonRecord.getLinks(), iso3lang).forEach(result::addLinksItem);

        return result;
    }

    /** Converts the index overviews to thumbnails. Overviews without a URL are skipped. */
    static List<OgcApiRecordsThumbnailsDto> convertThumbnails(List<Overview> overviews, String iso3lang) {
        if (overviews == null) {
            return List.of();
        }
        return overviews.stream()
                .filter(overview -> !isBlank(overview.getUrl()))
                .map(overview -> new OgcApiRecordsThumbnailsDto()
                        .name(getLangString(overview.getName(), iso3lang))
                        .url(overview.getUrl().trim()))
                .toList();
    }

    /**
     * Converts the index formats to OGC API formats, skipping blank and duplicate names.
     *
     * @param formats index format names (can be null)
     * @param resolver to find the media type
     * @return formats, empty if none
     */
    static List<OgcApiRecordsFormatDto> convertFormats(List<String> formats, FormatMediaTypeResolver resolver) {
        if (formats == null) {
            return List.of();
        }
        var seen = new HashSet<String>();
        var result = new ArrayList<OgcApiRecordsFormatDto>();
        for (var format : formats) {
            if (isBlank(format)) {
                continue;
            }
            var name = format.trim();
            if (!seen.add(name.toLowerCase(Locale.ROOT))) {
                continue;
            }
            var dto = new OgcApiRecordsFormatDto().name(name);
            var mediaType = resolver.resolve(name);
            if (mediaType != null) {
                dto.setMediaType(mediaType);
            }
            result.add(dto);
        }
        return result;
    }

    /**
     * Converts the index record distribution links to OGC API links. Links without a valid URL are skipped.
     *
     * @param links index record links (can be null)
     * @param iso3lang language (From request) - 3 letter iso lang value (i.e. 'eng')
     * @return OGC API links.
     */
    static List<OgcApiRecordsLinkDto> convertLinks(List<Link> links, String iso3lang) {
        if (links == null) {
            return List.of();
        }
        var result = new ArrayList<OgcApiRecordsLinkDto>();
        for (var link : links) {
            var url = getLangString(link.getUrl(), iso3lang);
            if (isBlank(url)) {
                continue;
            }
            try {
                var dto = new OgcApiRecordsLinkDto()
                        .href(new URI(url.trim()))
                        .rel("download".equalsIgnoreCase(link.getFunction()) ? "enclosure" : "related")
                        // the index has an empty mime type, not null, for links without one
                        .type(isBlank(link.getMimeType()) ? null : link.getMimeType())
                        .title(getLangString(link.getName(), iso3lang));
                // the protocol (e.g. OGC:WMS) isn't a media type, so it goes in profile
                if (!isBlank(link.getProtocol())) {
                    dto.profile(List.of(link.getProtocol()));
                }
                result.add(dto);
            } catch (URISyntaxException e) {
                // invalid url in metadata, skip it
            }
        }
        return result;
    }
}
