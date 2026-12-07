package org.hl7.davinci.priorauth;

import java.net.InetSocketAddress;

import com.fasterxml.jackson.core.Version;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.cfg.PackageVersion;

import org.junit.Assert;
import org.junit.Test;

public class JacksonDatabindSecurityTest {

    private static final Version MIN_PATCHED_VERSION = new Version(2, 18, 12, null,
            "com.fasterxml.jackson.core", "jackson-databind");

    @Test
    public void runtimeJacksonDatabindIsPatched() {
        Version runtime = PackageVersion.VERSION;
        Assert.assertTrue("jackson-databind " + runtime + " is older than " + MIN_PATCHED_VERSION,
                runtime.compareTo(MIN_PATCHED_VERSION) >= 0);
    }

    @Test
    public void inetSocketAddressIsNotResolvedDuringDeserialization() throws Exception {
        InetSocketAddress address = new ObjectMapper().readValue("\"localhost:8080\"", InetSocketAddress.class);
        Assert.assertTrue("DNS lookup must not happen during deserialization", address.isUnresolved());
        Assert.assertEquals("localhost", address.getHostString());
        Assert.assertEquals(8080, address.getPort());
    }
}
