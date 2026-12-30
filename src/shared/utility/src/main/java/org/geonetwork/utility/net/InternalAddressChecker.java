/*
 * SPDX-FileCopyrightText: 2001 FAO-UN and others <geonetwork@osgeo.org>
 * SPDX-License-Identifier: GPL-2.0-or-later
 */
package org.geonetwork.utility.net;

import java.net.InetAddress;
import java.net.UnknownHostException;
import lombok.extern.slf4j.Slf4j;

/** Tells whether a host is on the internal network, to keep URLs given by users away from it. */
@Slf4j
public class InternalAddressChecker {

    /** Same as {@link InetAddress#getAllByName(String)}, can be replaced in tests to avoid real DNS lookups. */
    @FunctionalInterface
    public interface HostResolver {
        InetAddress[] resolve(String host) throws UnknownHostException;
    }

    private final HostResolver hostResolver;

    public InternalAddressChecker() {
        this(InetAddress::getAllByName);
    }

    public InternalAddressChecker(HostResolver hostResolver) {
        this.hostResolver = hostResolver;
    }

    /**
     * Resolve {@code host} and return true if ANY resolved address is loopback, any-local (0.0.0.0/8 and ::),
     * link-local (169.254.0.0/16, fe80::/10), site-local (RFC 1918, deprecated IPv6 fec0::/10), multicast, CGNAT
     * (100.64.0.0/10), reserved or broadcast (240.0.0.0/4), or IPv6 unique-local (fc00::/7). Resolving via
     * {@link InetAddress} also normalizes alternate IP encodings (decimal/hex/octal) and IPv6 literals, closing those
     * bypass classes.
     *
     * @throws UnknownHostException if the host can't be resolved, so it can't be trusted either
     */
    public boolean isInternal(String host) throws UnknownHostException {
        InetAddress[] addresses = hostResolver.resolve(host);
        if (addresses.length == 0) {
            return true;
        }
        for (InetAddress address : addresses) {
            if (isInternal(address)) {
                log.warn("Host '{}' resolves to internal/special address {}", host, address.getHostAddress());
                return true;
            }
        }
        return false;
    }

    private static boolean isInternal(InetAddress address) {
        if (address.isLoopbackAddress()
                || address.isAnyLocalAddress()
                || address.isLinkLocalAddress()
                || address.isSiteLocalAddress()
                || address.isMulticastAddress()) {
            return true;
        }
        byte[] b = address.getAddress();
        if (b.length == 4) {
            int o1 = b[0] & 0xFF;
            int o2 = b[1] & 0xFF;
            // 0.0.0.0/8 ("this network"), CGNAT 100.64.0.0/10 and 240.0.0.0/4 (reserved, broadcast).
            return o1 == 0 || (o1 == 100 && o2 >= 64 && o2 <= 127) || o1 >= 240;
        }
        // IPv6 unique-local addresses fc00::/7 (first 7 bits = 1111110).
        return b.length == 16 && (b[0] & 0xFE) == 0xFC;
    }
}
