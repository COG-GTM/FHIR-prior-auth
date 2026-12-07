package org.hl7.davinci.priorauth;

import java.io.File;
import java.net.URL;
import java.nio.file.FileSystems;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.PosixFilePermission;
import java.util.EnumSet;
import java.util.Set;
import java.util.jar.JarFile;
import java.util.stream.Stream;

import com.google.common.collect.ImmutableList;
import com.google.common.io.FileBackedOutputStream;

import org.junit.Assert;
import org.junit.Assume;
import org.junit.Test;

/**
 * Regression tests for JFrog Xray XRAY-521987 (CVE-2023-2976), XRAY-1141807 (CVE-2026-102554)
 * and XRAY-1152460 (CVE-2026-118042) in com.google.guava:guava.
 */
public class GuavaSecurityTest {

    private static final int[] MIN_SAFE_VERSION = { 33, 8, 0 };

    @Test
    public void guavaVersionIsPatched() throws Exception {
        URL location = ImmutableList.class.getProtectionDomain().getCodeSource().getLocation();
        String version;
        try (JarFile jar = new JarFile(new File(location.toURI()))) {
            version = jar.getManifest().getMainAttributes().getValue("Bundle-Version");
        }
        Assert.assertNotNull("Guava Bundle-Version missing", version);
        String[] parts = version.split("\\.");
        for (int i = 0; i < MIN_SAFE_VERSION.length; i++) {
            int actual = Integer.parseInt(parts[i]);
            if (actual != MIN_SAFE_VERSION[i]) {
                Assert.assertTrue("Guava " + version + " is vulnerable; need >= 33.8.0", actual > MIN_SAFE_VERSION[i]);
                return;
            }
        }
    }

    @Test
    public void fileBackedOutputStreamTempFileIsOwnerOnly() throws Exception {
        Assume.assumeTrue(FileSystems.getDefault().supportedFileAttributeViews().contains("posix"));
        Path tmpDir = Files.createTempDirectory("guava-fbos-test");
        String originalTmpDir = System.getProperty("java.io.tmpdir");
        System.setProperty("java.io.tmpdir", tmpDir.toString());
        FileBackedOutputStream out = new FileBackedOutputStream(1);
        try {
            out.write(new byte[16]);
            out.flush();
            Path tempFile;
            try (Stream<Path> files = Files.list(tmpDir)) {
                tempFile = files.findFirst().orElse(null);
            }
            Assert.assertNotNull("FileBackedOutputStream did not honor java.io.tmpdir", tempFile);
            Set<PosixFilePermission> perms = Files.getPosixFilePermissions(tempFile);
            Assert.assertEquals(EnumSet.of(PosixFilePermission.OWNER_READ, PosixFilePermission.OWNER_WRITE), perms);
        } finally {
            System.setProperty("java.io.tmpdir", originalTmpDir);
            out.reset();
            try (Stream<Path> files = Files.list(tmpDir)) {
                files.forEach(p -> p.toFile().delete());
            }
            Files.deleteIfExists(tmpDir);
        }
    }
}
