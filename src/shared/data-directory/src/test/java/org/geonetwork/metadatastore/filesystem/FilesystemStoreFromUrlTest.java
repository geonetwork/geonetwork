/*
 * SPDX-FileCopyrightText: 2001 FAO-UN and others <geonetwork@osgeo.org>
 * SPDX-License-Identifier: GPL-2.0-or-later
 */
package org.geonetwork.metadatastore.filesystem;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.io.ByteArrayInputStream;
import java.net.URI;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import org.geonetwork.data.DataDirectory;
import org.geonetwork.domain.Metadata;
import org.geonetwork.metadata.IMetadataAccessManager;
import org.geonetwork.metadata.IMetadataManager;
import org.geonetwork.metadatastore.MetadataResourceVisibility;
import org.geonetwork.metadatastore.RemoteFileReader;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class FilesystemStoreFromUrlTest {

    private static final String UUID = "uuid";
    private static final int ID = 1;

    @TempDir
    private Path dataDir;

    private final IMetadataAccessManager accessManager = mock(IMetadataAccessManager.class);
    private final RemoteFileReader remoteFileReader = mock(RemoteFileReader.class);
    private FilesystemStore store;
    private URL url;

    @BeforeEach
    void setUp() throws Exception {
        Metadata metadata = new Metadata();
        metadata.setId(ID);
        IMetadataManager metadataManager = mock(IMetadataManager.class);
        when(metadataManager.findMetadataByUuid(UUID, false)).thenReturn(metadata);
        when(metadataManager.getMetadataDir(any(), eq(ID))).thenReturn(dataDir);

        store = new FilesystemStore(metadataManager, accessManager, mock(DataDirectory.class), remoteFileReader);
        url = URI.create("https://example.org/docs/report.txt?v=1").toURL();
    }

    @Test
    void fileIsStored() throws Exception {
        when(accessManager.canEdit(ID)).thenReturn(true);
        when(remoteFileReader.open(url))
                .thenReturn(new ByteArrayInputStream("content".getBytes(StandardCharsets.UTF_8)));

        store.putResource(UUID, url, MetadataResourceVisibility.PUBLIC, false);

        assertEquals("content", Files.readString(dataDir.resolve("public/report.txt")));
    }

    @Test
    void nothingIsDownloaded_whenUserCannotEditTheRecord() throws Exception {
        when(accessManager.canEdit(ID)).thenReturn(false);

        assertThrows(
                SecurityException.class, () -> store.putResource(UUID, url, MetadataResourceVisibility.PUBLIC, false));

        verify(remoteFileReader, never()).open(any());
    }
}
