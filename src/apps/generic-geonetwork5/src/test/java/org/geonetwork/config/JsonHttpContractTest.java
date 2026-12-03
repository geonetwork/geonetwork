/*
 * SPDX-FileCopyrightText: 2001 FAO-UN and others <geonetwork@osgeo.org>
 * SPDX-License-Identifier: GPL-2.0-or-later
 */
package org.geonetwork.config;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.fasterxml.jackson.databind.ObjectMapper;
import java.text.SimpleDateFormat;
import java.time.Instant;
import java.util.Date;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Primary;
import org.springframework.http.MediaType;
import org.springframework.test.context.ContextConfiguration;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

/**
 * Pins the JSON produced and accepted by plain-object REST endpoints (the ones not using a custom formatter).
 *
 * <p>It runs Spring Boot's own MVC message converter setup with the application ObjectMapper, so it fails if the mapper
 * used for HTTP changes (e.g. Spring Boot 4 switching to Jackson 3) or if its settings drift.
 */
@WebMvcTest
@AutoConfigureMockMvc(addFilters = false)
@ContextConfiguration(classes = {JsonHttpContractTest.MapperConfig.class, JsonHttpContractTest.SampleController.class})
class JsonHttpContractTest {

    private static final Date CREATED = new Date(1704164645123L); // 2024-01-02T03:04:05.123Z
    private static final Instant UPDATED = Instant.parse("2024-01-02T03:04:05Z");

    @Autowired
    private MockMvc mockMvc;

    @Test
    void serialization() throws Exception {
        // The custom date pattern uses the JVM default time zone
        String created = new SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss.SSS'Z'").format(CREATED);

        // declaration order kept; null, empty string and empty list omitted
        mockMvc.perform(get("/test/json-contract"))
                .andExpect(status().isOk())
                .andExpect(content()
                        .string("{\"title\":\"x\",\"created\":\"" + created
                                + "\",\"updated\":\"2024-01-02T03:04:05Z\",\"tags\":[\"b\",\"a\"]}"));
    }

    @Test
    void singleValueAcceptedAsArray() throws Exception {
        mockMvc.perform(post("/test/json-contract")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"title\":\"x\",\"tags\":\"a\"}"))
                .andExpect(status().isOk())
                .andExpect(content().string("{\"title\":\"x\",\"tags\":[\"a\"]}"));
    }

    @Test
    void singleValueArrayUnwrapped() throws Exception {
        mockMvc.perform(post("/test/json-contract")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"title\":[\"x\"]}"))
                .andExpect(status().isOk())
                .andExpect(content().string("{\"title\":\"x\"}"));
    }

    @Test
    void unknownPropertyRejected() throws Exception {
        mockMvc.perform(post("/test/json-contract")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"title\":\"x\",\"unknown\":1}"))
                .andExpect(status().isBadRequest());
    }

    // fields deliberately not in alphabetical order
    record Sample(
            String title,
            String description,
            String note,
            List<String> keywords,
            Date created,
            Instant updated,
            List<String> tags) {}

    @RestController
    static class SampleController {

        @GetMapping("/test/json-contract")
        Sample get() {
            return new Sample("x", null, "", List.of(), CREATED, UPDATED, List.of("b", "a"));
        }

        @PostMapping("/test/json-contract")
        Sample echo(@RequestBody Sample sample) {
            return sample;
        }
    }

    @Configuration
    static class MapperConfig {

        @Bean
        @Primary
        ObjectMapper objectMapper() {
            return new WebConfig().objectMapper();
        }
    }
}
