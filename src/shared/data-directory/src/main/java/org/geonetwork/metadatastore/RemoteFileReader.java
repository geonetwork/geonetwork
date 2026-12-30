/*
 * SPDX-FileCopyrightText: 2001 FAO-UN and others <geonetwork@osgeo.org>
 * SPDX-License-Identifier: GPL-2.0-or-later
 */
package org.geonetwork.metadatastore;

import java.io.IOException;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.InetAddress;
import java.net.Proxy;
import java.net.ProxySelector;
import java.net.URI;
import java.net.URL;
import java.net.UnknownHostException;
import java.util.List;
import java.util.Set;
import java.util.regex.Pattern;
import org.geonetwork.utility.net.InternalAddressChecker;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Component;

/** Reads files from URLs given by users: http(s) only, and no internal hosts unless allowed in the configuration. */
@Component
@ConfigurationProperties(prefix = "geonetwork.attachments")
public class RemoteFileReader {
    private static final int MAX_REDIRECTS = 20;
    private static final Set<Integer> REDIRECT_CODES = Set.of(301, 302, 303, 307, 308);

    // With a dot and no number at the end: not "intranet", nor an IP in an unusual format like "0x7f.0x1"
    private static final Pattern PUBLIC_NAME =
            Pattern.compile("([\\p{L}\\p{M}\\p{N}_-]+\\.)+\\p{L}[\\p{L}\\p{M}\\p{N}-]*");

    private final InternalAddressChecker internalAddressChecker = new InternalAddressChecker();

    private List<String> allowedInternalHosts = List.of();

    public List<String> getAllowedInternalHosts() {
        return List.copyOf(allowedInternalHosts);
    }

    public void setAllowedInternalHosts(List<String> allowedInternalHosts) {
        this.allowedInternalHosts = List.copyOf(allowedInternalHosts);
    }

    /** The caller must close the stream. */
    public InputStream open(URL fileUrl) throws IOException {
        URL url = fileUrl;
        for (int i = 0; i <= MAX_REDIRECTS; i++) {
            checkAllowed(url);
            HttpURLConnection connection = (HttpURLConnection) url.openConnection();
            // Redirects are followed here, so that each one is checked too
            connection.setInstanceFollowRedirects(false);
            String location = connection.getHeaderField("Location");
            if (location == null || !REDIRECT_CODES.contains(connection.getResponseCode())) {
                return connection.getInputStream();
            }
            connection.disconnect();
            url = getRedirectUrl(url, location);
        }
        throw new IOException(String.format("Too many redirects for '%s'.", fileUrl));
    }

    @SuppressWarnings("deprecation") // new URL(URL, String) resolves a Location header like browsers do
    static URL getRedirectUrl(URL url, String location) throws IOException {
        URL redirectUrl = new URL(url, location);
        if ("https".equals(url.getProtocol()) && !"https".equals(redirectUrl.getProtocol())) {
            throw new AccessDeniedException(
                    String.format("Insecure redirect from '%s' to '%s' is not followed.", url, redirectUrl));
        }
        return redirectUrl;
    }

    private void checkAllowed(URL url) throws IOException {
        boolean isHttp = "http".equals(url.getProtocol()) || "https".equals(url.getProtocol());
        if (!isHttp || !isHostAllowed(url)) {
            throw new AccessDeniedException(String.format("Files can't be added from '%s'.", url));
        }
    }

    private boolean isHostAllowed(URL url) throws UnknownHostException {
        String host = normalizeHost(url.getHost());
        if (host.isBlank()) {
            return false;
        }
        if (allowedInternalHosts.stream().map(RemoteFileReader::normalizeHost).anyMatch(host::equalsIgnoreCase)) {
            return true;
        }
        // "0177.0.0.1" is 177.0.0.1 for Java, but it can be 127.0.0.1 for an outbound proxy
        if (host.matches("[\\d.]+")
                && !InetAddress.getByName(host).getHostAddress().equals(host)) {
            return false;
        }
        try {
            return !internalAddressChecker.isInternal(host);
        } catch (UnknownHostException e) {
            // An outbound proxy may know hosts that we can't resolve
            if (PUBLIC_NAME.matcher(host).matches() && usesOutboundProxy(url)) {
                return true;
            }
            throw e;
        }
    }

    /** Removes the brackets of IPv6 addresses and the dot at the end of absolute names ("example.org."). */
    private static String normalizeHost(String host) {
        String name = host.replace("[", "").replace("]", "");
        return name.endsWith(".") ? name.substring(0, name.length() - 1) : name;
    }

    private static boolean usesOutboundProxy(URL url) {
        ProxySelector proxySelector = ProxySelector.getDefault();
        if (proxySelector == null) {
            return false;
        }
        // Without the user info, it can have characters that are not valid in a URI
        String port = url.getPort() == -1 ? "" : ":" + url.getPort();
        URI site = URI.create(url.getProtocol() + "://" + url.getHost() + port);
        return proxySelector.select(site).stream().anyMatch(proxy -> proxy.type() != Proxy.Type.DIRECT);
    }
}
