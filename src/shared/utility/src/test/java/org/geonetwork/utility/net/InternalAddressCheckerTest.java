/*
 * SPDX-FileCopyrightText: 2001 FAO-UN and others <geonetwork@osgeo.org>
 * SPDX-License-Identifier: GPL-2.0-or-later
 */
package org.geonetwork.utility.net;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.net.InetAddress;
import java.net.UnknownHostException;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

class InternalAddressCheckerTest {

    // IP literals are parsed without any DNS lookup
    private final InternalAddressChecker checker = new InternalAddressChecker();

    @ParameterizedTest
    @ValueSource(
            strings = {
                "127.0.0.1",
                "0.0.0.0",
                "10.1.2.3",
                "172.16.5.5",
                "192.168.1.1",
                "169.254.169.254",
                "100.64.0.1",
                "240.0.0.1",
                "255.255.255.255",
                "[::1]",
                "[fc00::1]",
                "[::ffff:127.0.0.1]",
                ""
            })
    void internalAddresses(String host) throws Exception {
        assertTrue(checker.isInternal(host));
    }

    @ParameterizedTest
    @ValueSource(strings = {"93.184.216.34", "172.32.0.1", "100.128.0.1", "[2606:2800:220:1::1]"})
    void publicAddresses(String host) throws Exception {
        assertFalse(checker.isInternal(host));
    }

    @Test
    void oneInternalAddressIsEnough() throws Exception {
        var mixed = new InternalAddressChecker(
                host -> new InetAddress[] {InetAddress.getByName("93.184.216.34"), InetAddress.getByName("10.0.0.5")});
        assertTrue(mixed.isInternal("example.org"));
    }

    @Test
    void unknownHost_isReported() {
        var failing = new InternalAddressChecker(host -> {
            throw new UnknownHostException(host);
        });
        assertThrows(UnknownHostException.class, () -> failing.isInternal("does-not-resolve.test"));
    }
}
