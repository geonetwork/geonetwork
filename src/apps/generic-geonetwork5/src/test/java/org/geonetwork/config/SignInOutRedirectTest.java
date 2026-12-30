/*
 * SPDX-FileCopyrightText: 2001 FAO-UN and others <geonetwork@osgeo.org>
 * SPDX-License-Identifier: GPL-2.0-or-later
 */
package org.geonetwork.config;

import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.oauth2Login;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.redirectedUrl;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.view;

import org.geonetwork.security.GeoNetworkOAuth2UserService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.Answers;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Import;
import org.springframework.security.config.oauth2.client.CommonOAuth2Provider;
import org.springframework.security.core.userdetails.User;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.security.oauth2.client.registration.ClientRegistrationRepository;
import org.springframework.security.oauth2.client.registration.InMemoryClientRegistrationRepository;
import org.springframework.security.provisioning.InMemoryUserDetailsManager;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.context.junit.jupiter.web.SpringJUnitWebConfig;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;
import org.springframework.web.servlet.config.annotation.EnableWebMvc;

/** Redirects after sign-in and sign-out, with an external provider configured and geonetwork.home not set. */
@SpringJUnitWebConfig(SignInOutRedirectTest.TestConfig.class)
@MockitoBean(types = GeoNetworkOAuth2UserService.class, answers = Answers.CALLS_REAL_METHODS)
class SignInOutRedirectTest {

    private static final String HOME = "/geonetwork/";

    private MockMvc mockMvc;

    @BeforeEach
    void setUp(WebApplicationContext context) {
        mockMvc = MockMvcBuilders.webAppContextSetup(context)
                .apply(springSecurity())
                .build();
    }

    // MockMvc requests are on http://localhost
    @ParameterizedTest
    @ValueSource(
            strings = {
                "/",
                "/geonetwork/srv/eng/catalog.search#/search?any=water",
                "http://localhost/geonetwork/srv/eng/catalog.search#/metadata/123"
            })
    void sameSite_isFollowed(String redirectUrl) throws Exception {
        mockMvc.perform(signIn().param("redirectUrl", redirectUrl)).andExpect(redirectedUrl(redirectUrl));
        mockMvc.perform(signOut().param("redirectUrl", redirectUrl)).andExpect(redirectedUrl(redirectUrl));
    }

    @ParameterizedTest
    @ValueSource(
            strings = {
                "",
                "https://evil.example",
                "//evil.example",
                "/\\evil.example",
                "/\t/evil.example",
                "\\\\evil.example",
                "javascript:alert(1)",
                "https://localhost/geonetwork",
                "http://localhost:8080/geonetwork",
                "http://localhost.evil.example/",
                "http://localhost@evil.example/"
            })
    void otherSite_goesHome(String redirectUrl) throws Exception {
        mockMvc.perform(signIn().param("redirectUrl", redirectUrl)).andExpect(redirectedUrl(HOME));
        mockMvc.perform(signOut().param("redirectUrl", redirectUrl)).andExpect(redirectedUrl(HOME));
    }

    @Test
    void signOut_ofExternalUser_doesNotLeaveTheSite() throws Exception {
        mockMvc.perform(signOut().with(oauth2Login()).param("redirectUrl", "https://evil.example"))
                .andExpect(redirectedUrl(HOME));
    }

    @Test
    void behindProxy_usesThePublicHost() throws Exception {
        // What ForwardedHeaderFilter gives us from the X-Forwarded-* headers
        mockMvc.perform(signOut()
                        .with(request -> {
                            request.setScheme("https");
                            request.setServerName("gn.example.org");
                            request.setServerPort(443);
                            return request;
                        })
                        .param("redirectUrl", "https://gn.example.org/geonetwork/srv"))
                .andExpect(redirectedUrl("https://gn.example.org/geonetwork/srv"));
    }

    @Test
    void noRedirectUrl_goesHome() throws Exception {
        mockMvc.perform(signIn()).andExpect(redirectedUrl(HOME));
        mockMvc.perform(signOut()).andExpect(redirectedUrl(HOME));
    }

    @Test
    void rootShowsTheHomePage() throws Exception {
        mockMvc.perform(get("/geonetwork/").contextPath("/geonetwork")).andExpect(view().name("home"));
    }

    private static MockHttpServletRequestBuilder signIn() {
        return post("/geonetwork/api/user/signin")
                .contextPath("/geonetwork")
                .param("username", "user")
                .param("password", "password");
    }

    private static MockHttpServletRequestBuilder signOut() {
        return get("/geonetwork/api/user/signout").contextPath("/geonetwork");
    }

    @Configuration
    @EnableWebMvc
    @Import({WebSecurityConfiguration.class, MvcConfiguration.class})
    static class TestConfig {

        @Bean
        UserDetailsService userDetailsService() {
            return new InMemoryUserDetailsManager(User.withUsername("user")
                    .password("{noop}password")
                    .roles("Editor")
                    .build());
        }

        @Bean
        ClientRegistrationRepository clientRegistrationRepository() {
            return new InMemoryClientRegistrationRepository(CommonOAuth2Provider.GITHUB
                    .getBuilder("github")
                    .clientId("id")
                    .clientSecret("secret")
                    .build());
        }
    }
}
