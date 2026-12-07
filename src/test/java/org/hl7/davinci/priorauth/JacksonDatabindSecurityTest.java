package org.hl7.davinci.priorauth;

import java.net.InetSocketAddress;
import java.util.Map;

import com.fasterxml.jackson.core.Version;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.cfg.PackageVersion;

import org.junit.Assert;
import org.junit.Test;

public class JacksonDatabindSecurityTest {

    // Lowest patch per release line that fixes all listed JFrog Xray issues (2.19.x and 2.20.x have no fix).
    private static final Map<Integer, Integer> MIN_PATCH_BY_2X_MINOR = Map.of(18, 12, 21, 8, 22, 4);

    @Test
    public void runtimeJacksonDatabindIsPatched() {
        Version runtime = PackageVersion.VERSION;
        int minor = runtime.getMinorVersion();
        boolean patched = runtime.getMajorVersion() == 2
                && (minor > 22 || (MIN_PATCH_BY_2X_MINOR.containsKey(minor)
                        && runtime.getPatchLevel() >= MIN_PATCH_BY_2X_MINOR.get(minor)));
        Assert.assertTrue("jackson-databind " + runtime + " is not a patched release", patched);
    }

    @Test
    public void inetSocketAddressIsNotResolvedDuringDeserialization() throws Exception {
        InetSocketAddress address = new ObjectMapper().readValue("\"localhost:8080\"", InetSocketAddress.class);
        Assert.assertTrue("DNS lookup must not happen during deserialization", address.isUnresolved());
        Assert.assertEquals("localhost", address.getHostString());
        Assert.assertEquals(8080, address.getPort());
    }
}
