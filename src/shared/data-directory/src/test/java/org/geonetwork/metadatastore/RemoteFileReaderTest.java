/*
 * SPDX-FileCopyrightText: 2001 FAO-UN and others <geonetwork@osgeo.org>
 * SPDX-License-Identifier: GPL-2.0-or-later
 */
package org.geonetwork.metadatastore;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.ProxySelector;
import java.net.URI;
import java.net.URL;
import java.net.UnknownHostException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.security.access.AccessDeniedException;

/** The test server is on 127.0.0.1, so it is an internal host: only reachable when it is in the allowed ones. */
class RemoteFileReaderTest {

    private final AtomicInteger fileRequests = new AtomicInteger();
    private final RemoteFileReader reader = new RemoteFileReader();
    private final ProxySelector defaultProxySelector = ProxySelector.getDefault();
    private HttpServer server;

    @BeforeEach
    void startServer() throws IOException {
        // No outbound proxy, even if the JVM running the tests has one
        ProxySelector.setDefault(ProxySelector.of(null));
        server = HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0);
        server.createContext("/file.txt", exchange -> {
            fileRequests.incrementAndGet();
            byte[] content = "content".getBytes(StandardCharsets.UTF_8);
            exchange.sendResponseHeaders(200, content.length);
            exchange.getResponseBody().write(content);
            exchange.close();
        });
        redirect("/relative", "/file.txt");
        redirect("/other-host", serverUrl("localhost", "/file.txt").toString());
        redirect("/to-file", "file:///etc/hostname");
        redirect("/loop", "/loop");
        redirect("/hop0", "/file.txt");
        for (int i = 1; i < 10; i++) {
            redirect("/hop" + i, "/hop" + (i - 1));
        }
        server.start();
    }

    @AfterEach
    void stopServer() {
        ProxySelector.setDefault(defaultProxySelector);
        server.stop(0);
    }

    @Test
    void internalHost_isRefusedByDefault() {
        assertThrows(AccessDeniedException.class, () -> reader.open(serverUrl("127.0.0.1", "/file.txt")));
        assertEquals(0, fileRequests.get());
    }

    @Test
    void internalHost_isReadWhenAllowed() throws Exception {
        reader.setAllowedInternalHosts(List.of("files.example.org", "LOCALHOST"));
        assertEquals("content", read(serverUrl("localhost", "/file.txt")));
    }

    @ParameterizedTest
    @ValueSource(strings = {"ftp://93.184.216.34/file.txt", "jar:http://93.184.216.34/a.jar!/file.txt"})
    void onlyHttpIsAccepted(String url) {
        assertThrows(
                AccessDeniedException.class, () -> reader.open(URI.create(url).toURL()));
    }

    @Test
    void localFile_isRefused(@TempDir Path dir) throws Exception {
        URL file = Files.writeString(dir.resolve("file.txt"), "content").toUri().toURL();
        assertThrows(AccessDeniedException.class, () -> reader.open(file));
    }

    @Test
    void emptyHost_isRefused() {
        reader.setAllowedInternalHosts(List.of("files.example.org", ""));
        assertThrows(AccessDeniedException.class, () -> reader.open(serverUrl("", "/file.txt")));
    }

    @ParameterizedTest
    @ValueSource(strings = {"files.example.invalid", "user%name@files.example.invalid"})
    void unknownHost_isReported(String authority) {
        assertThrows(UnknownHostException.class, () -> reader.open(url("http://" + authority + "/file.txt")));
    }

    @Test
    void unknownHost_isReportedWithoutProxySelector() {
        ProxySelector.setDefault(null);
        assertThrows(UnknownHostException.class, () -> reader.open(url("http://files.example.invalid/file.txt")));
    }

    @ParameterizedTest
    @ValueSource(strings = {"files.example.invalid", "files.example.invalid.", "my_files.example.invalid:8080"})
    void unknownHost_isReadThroughTheOutboundProxy(String authority) throws Exception {
        useServerAsOutboundProxy();
        assertEquals("content", read(url("http://" + authority + "/file.txt")));
    }

    @ParameterizedTest
    @ValueSource(strings = {"0x7f000001", "0x7f.0x1", "0177.0.0.1", "127.1", "localhost."})
    void unusualInternalHost_isNotSentToTheOutboundProxy(String host) {
        useServerAsOutboundProxy();
        // Either refused or unknown, it depends on what the system can resolve
        assertThrows(Exception.class, () -> reader.open(url("http://" + host + "/file.txt")));
        assertEquals(0, fileRequests.get());
    }

    @Test
    void allowedHost_canEndWithADot() throws Exception {
        useServerAsOutboundProxy();
        reader.setAllowedInternalHosts(List.of("localhost"));
        assertEquals("content", read(url("http://localhost./file.txt")));
    }

    @Test
    void internalHost_isRefusedWithAnOutboundProxyToo() {
        useServerAsOutboundProxy();
        assertThrows(AccessDeniedException.class, () -> reader.open(serverUrl("127.0.0.1", "/file.txt")));
        assertEquals(0, fileRequests.get());
    }

    @ParameterizedTest
    @ValueSource(strings = {"::1", "[::1]"})
    void ipv6Host_canBeAllowed(String allowedHost) throws Exception {
        // Through the proxy, as the machine running the tests may not have IPv6
        useServerAsOutboundProxy();
        reader.setAllowedInternalHosts(List.of(allowedHost));
        assertEquals("content", read(URI.create("http://[::1]/file.txt").toURL()));
    }

    @ParameterizedTest
    @ValueSource(strings = {"/relative", "/hop9"})
    void redirect_isFollowed(String path) throws Exception {
        reader.setAllowedInternalHosts(List.of("127.0.0.1"));
        assertEquals("content", read(serverUrl("127.0.0.1", path)));
    }

    @Test
    void redirect_canGoToHttpsButNotBack() throws Exception {
        URL http = URI.create("http://example.org/a").toURL();
        URL https = URI.create("https://example.org/a").toURL();

        assertEquals(
                https.toString(),
                RemoteFileReader.getRedirectUrl(http, https.toString()).toString());
        assertThrows(AccessDeniedException.class, () -> RemoteFileReader.getRedirectUrl(https, http.toString()));
    }

    @ParameterizedTest
    @ValueSource(strings = {"/other-host", "/to-file"})
    void redirect_isCheckedToo(String path) {
        // localhost is not in the list
        reader.setAllowedInternalHosts(List.of("127.0.0.1"));
        assertThrows(AccessDeniedException.class, () -> reader.open(serverUrl("127.0.0.1", path)));
        assertEquals(0, fileRequests.get());
    }

    @Test
    void redirectLoop_isStopped() {
        reader.setAllowedInternalHosts(List.of("127.0.0.1"));
        assertThrows(IOException.class, () -> reader.open(serverUrl("127.0.0.1", "/loop")));
    }

    private void useServerAsOutboundProxy() {
        ProxySelector.setDefault(ProxySelector.of(server.getAddress()));
    }

    private void redirect(String path, String location) {
        server.createContext(path, exchange -> {
            exchange.getResponseHeaders().add("Location", location);
            exchange.sendResponseHeaders(302, -1);
            exchange.close();
        });
    }

    private URL serverUrl(String host, String path) throws IOException {
        return URI.create("http://" + host + ":" + server.getAddress().getPort() + path)
                .toURL();
    }

    /** Not through URI, which refuses some of the URLs that users can send. */
    @SuppressWarnings("deprecation")
    private static URL url(String url) throws IOException {
        return new URL(url);
    }

    private String read(URL url) throws IOException {
        try (var stream = reader.open(url)) {
            return new String(stream.readAllBytes(), StandardCharsets.UTF_8);
        }
    }
}
