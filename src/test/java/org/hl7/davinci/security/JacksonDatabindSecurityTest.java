package org.hl7.davinci.security;

import java.io.InputStream;
import java.net.InetSocketAddress;
import java.util.List;

import com.fasterxml.jackson.core.Version;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.cfg.PackageVersion;

import org.hl7.davinci.rules.RequestMapping;
import org.junit.Assert;
import org.junit.Test;

public class JacksonDatabindSecurityTest {

    // Lowest 2.18.x release that fixes every JFrog Xray finding (XRAY-1008324 ... XRAY-1141104).
    private static final Version MIN_SAFE_VERSION = new Version(2, 18, 12, null, "com.fasterxml.jackson.core",
            "jackson-databind");

    @Test
    public void databindVersionIsPatched() {
        Version runtime = PackageVersion.VERSION;
        Assert.assertTrue("jackson-databind " + runtime + " is vulnerable; need >= " + MIN_SAFE_VERSION,
                runtime.compareTo(MIN_SAFE_VERSION) >= 0);
    }

    @Test
    public void inetSocketAddressIsNotResolvedDuringDeserialization() throws Exception {
        // CVE-2026-54514: binding untrusted JSON must not trigger a DNS lookup.
        InetSocketAddress address = new ObjectMapper().readValue("\"localhost:8080\"", InetSocketAddress.class);
        Assert.assertTrue(address.isUnresolved());
        Assert.assertEquals("localhost", address.getHostString());
        Assert.assertEquals(8080, address.getPort());
    }

    @Test
    public void requestMappingTableStillDeserializes() throws Exception {
        try (InputStream in = Thread.currentThread().getContextClassLoader()
                .getResourceAsStream("requestMappingTable.json")) {
            List<RequestMapping> mappings = new ObjectMapper().readValue(in, new TypeReference<List<RequestMapping>>() {
            });
            Assert.assertFalse(mappings.isEmpty());
            Assert.assertNotNull(mappings.get(0).getProductOrService());
        }
    }
}
