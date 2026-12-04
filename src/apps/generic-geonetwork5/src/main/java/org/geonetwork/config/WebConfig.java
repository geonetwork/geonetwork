/*
 * SPDX-FileCopyrightText: 2001 FAO-UN and others <geonetwork@osgeo.org>
 * SPDX-License-Identifier: GPL-2.0-or-later
 */
package org.geonetwork.config;

import static com.fasterxml.jackson.databind.DeserializationFeature.ACCEPT_SINGLE_VALUE_AS_ARRAY;
import static com.fasterxml.jackson.databind.DeserializationFeature.UNWRAP_SINGLE_VALUE_ARRAYS;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.core.StreamReadFeature;
import com.fasterxml.jackson.databind.MapperFeature;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.json.JsonMapper;
import com.fasterxml.jackson.dataformat.xml.XmlMapper;
import java.text.SimpleDateFormat;
import java.util.List;
import java.util.TimeZone;
import lombok.SneakyThrows;
import lombok.extern.slf4j.Slf4j;
import org.geonetwork.application.formatters.MessageWriterUtil;
import org.springframework.beans.factory.BeanFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Primary;
import org.springframework.http.MediaType;
import org.springframework.http.converter.HttpMessageConverter;
import org.springframework.web.servlet.config.annotation.ContentNegotiationConfigurer;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

@Configuration
@Slf4j
public class WebConfig implements WebMvcConfigurer {

    private static final String DATE_FORMAT = "yyyy-MM-dd'T'HH:mm:ss.SSS'Z'";

    // same as ObjectMapper.setDefaultPropertyInclusion(NON_EMPTY): applies to values and to map/Optional contents
    private static final JsonInclude.Value NON_EMPTY_INCLUSION =
            JsonInclude.Value.construct(JsonInclude.Include.NON_EMPTY, JsonInclude.Include.NON_EMPTY);

    @Autowired
    private BeanFactory beanFactory;

    private MessageWriterUtil messageWriterUtil;

    /**
     * TODO: There is a circular dependency because WebConfig -> FormatterApiMessageWriter -> FormatterApi -> ... ->
     * IndexClient -> WebConfig. I've just explicitly gotten the FormatterApi at runtime instead of at instantiation.
     * This is a bit ugly, but ...
     *
     * <p>There are other circular dependencies - mostly because of the formatter -> index -> webconfig cycle.
     *
     * @throws Exception config?
     */
    void initDependencies() throws Exception {
        if (messageWriterUtil == null) {
            messageWriterUtil = beanFactory.getBean(MessageWriterUtil.class);
            messageWriterUtil.initialize();
        }
    }

    @SneakyThrows
    @Override
    public void configureContentNegotiation(ContentNegotiationConfigurer configurer) {

        initDependencies(); // this needs to happen EARLY

        configurer
                // .favorPathExtension(false)
                .favorParameter(true)
                .parameterName("f")
                // TODO: allow this to be set in environment var or .yml  Its useful for non-browser work.  Browsers
                // should ALWAYS use `?f=...`
                // NOTE: browser accepts header is a bit messy unless its explicitly set (i.e. ajax).
                .ignoreAcceptHeader(false) // no `f=...` will typically default to html in a brower
                .mediaType("xml", MediaType.APPLICATION_XML)
                .mediaType("html", MediaType.TEXT_HTML)
                .mediaType("json", MediaType.APPLICATION_JSON)
                .mediaType("geojson", MediaType.valueOf("application/geo+json"))
                .mediaType("rss", MediaType.valueOf("application/rss+xml"))
                .mediaType("sitemap", MediaType.valueOf("application/sitemap+xml"))
                .mediaType("rdfxml", MediaType.valueOf("application/rdf+xml"))
                .mediaType("application/rdf+xml", MediaType.valueOf("application/rdf+xml"))
                .mediaType("application/rdf xml", MediaType.valueOf("application/rdf+xml"))
                .mediaType(MediaType.APPLICATION_XML.toString(), MediaType.APPLICATION_XML)
                .mediaType(MediaType.TEXT_HTML.toString(), MediaType.TEXT_HTML)
                .mediaType(MediaType.APPLICATION_JSON.toString(), MediaType.APPLICATION_JSON)
                .mediaType("application/geo+json", MediaType.valueOf("application/geo+json"))
                .mediaType("application/rss+xml", MediaType.valueOf("application/rss+xml"))
                .mediaType("application/rss xml", MediaType.valueOf("application/rss+xml"))
                .mediaType("application/sitemap+xml", MediaType.valueOf("application/sitemap+xml"))
                .mediaType("application/sitemap xml", MediaType.valueOf("application/sitemap+xml"))
                .mediaType("application/geo json", MediaType.valueOf("application/geo+json"))
                .defaultContentType(MediaType.APPLICATION_JSON);

        configurer.mediaTypes(messageWriterUtil.getMediaTypes());
    }

    @SneakyThrows
    @Override
    public void configureMessageConverters(List<HttpMessageConverter<?>> messageConverters) {
        // put at start since the first matching converter is used.
        // spring will automatically put other general converters (like jackson json/xml) in this list.
        // Spring will also put in all the @Configuration message writers (will scan for them)
        initDependencies();
        messageConverters.addAll(0, messageWriterUtil.getFormatters());
    }

    @Override
    public void extendMessageConverters(List<HttpMessageConverter<?>> converters) {
        messageWriterUtil.setAllMessageConverters(converters);
    }

    /**
     * Generic object mapper to use in the system. NOTE: modifying this could have big impacts on other parts of the
     * system - esp ogcapi-records
     */
    @Bean
    @Primary
    public ObjectMapper objectMapper() {
        // Configured only through the builder: Jackson 3 mappers are immutable once built
        return JsonMapper.builder()
                .enable(MapperFeature.ALLOW_COERCION_OF_SCALARS)
                .enable(UNWRAP_SINGLE_VALUE_ARRAYS, ACCEPT_SINGLE_VALUE_AS_ARRAY)
                .defaultPropertyInclusion(NON_EMPTY_INCLUSION)
                .enable(StreamReadFeature.INCLUDE_SOURCE_IN_LOCATION)
                .findAndAddModules()
                .defaultDateFormat(utcDateFormat())
                .build();
    }

    @Bean
    public XmlMapper xmlMapper() {
        return XmlMapper.builder()
                .defaultUseWrapper(false)
                .enable(ACCEPT_SINGLE_VALUE_AS_ARRAY)
                .defaultPropertyInclusion(NON_EMPTY_INCLUSION)
                .enable(StreamReadFeature.INCLUDE_SOURCE_IN_LOCATION)
                .findAndAddModules()
                .defaultDateFormat(utcDateFormat())
                .build();
    }

    // the pattern ends in a literal 'Z', so the values must really be in UTC
    private static SimpleDateFormat utcDateFormat() {
        SimpleDateFormat format = new SimpleDateFormat(DATE_FORMAT);
        format.setTimeZone(TimeZone.getTimeZone("UTC"));
        return format;
    }
}
