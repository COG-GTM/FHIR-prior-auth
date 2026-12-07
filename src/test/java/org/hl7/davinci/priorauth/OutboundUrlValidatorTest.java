package org.hl7.davinci.priorauth;

import java.net.InetAddress;

import org.junit.Assert;
import org.junit.Test;

public class OutboundUrlValidatorTest {

    private static void assertRejected(String url) {
        try {
            OutboundUrlValidator.validate(url);
            Assert.fail("Expected " + url + " to be rejected");
        } catch (IllegalArgumentException e) {
            // expected
        }
    }

    @Test
    public void acceptsPublicHttpsEndpoint() {
        OutboundUrlValidator.validate("https://93.184.215.14/fhir/SubscriptionNotification");
        OutboundUrlValidator.validate("https://[2606:4700:4700::1111]/hook");
    }

    @Test
    public void rejectsNonHttpsAndMalformedEndpoints() {
        assertRejected(null);
        assertRejected("");
        assertRejected("http://93.184.215.14/hook");
        assertRejected("file:///etc/passwd");
        assertRejected("gopher://93.184.215.14/");
        assertRejected("https://93.184.215.14:70000/hook");
        assertRejected("https://93.184.215.14:0/hook");
        assertRejected("https:///nohost");
        assertRejected("https://user:pass@93.184.215.14/hook");
        assertRejected("not a url");
    }

    @Test
    public void rejectsInternalEndpoints() {
        assertRejected("https://localhost/hook");
        assertRejected("https://127.0.0.1:9015/fhir/debug");
        assertRejected("https://0.0.0.0/");
        assertRejected("https://10.42.18.21:9015/fhir");
        assertRejected("https://172.16.0.1/");
        assertRejected("https://192.168.1.1/");
        assertRejected("https://169.254.169.254/latest/meta-data/");
        assertRejected("https://100.64.0.1/");
        assertRejected("https://[::1]/");
        assertRejected("https://[fd00::1]/");
        assertRejected("https://[fe80::1]/");
        assertRejected("https://[::ffff:127.0.0.1]/");
        assertRejected("https://[64:ff9b::a9fe:a9fe]/");
        assertRejected("https://[64:ff9b:1::5db8:d70e]/");
        assertRejected("https://[2002:a00:1::]/");
    }

    @Test
    public void publicAddressCheck() throws Exception {
        Assert.assertTrue(OutboundUrlValidator.isPublicAddress(InetAddress.getByName("8.8.8.8")));
        Assert.assertFalse(OutboundUrlValidator.isPublicAddress(InetAddress.getByName("10.0.0.1")));
        Assert.assertFalse(OutboundUrlValidator.isPublicAddress(InetAddress.getByName("224.0.0.1")));
    }

    @Test(expected = java.net.UnknownHostException.class)
    public void dnsRejectsHostsResolvingToInternalAddresses() throws Exception {
        OutboundUrlValidator.PUBLIC_ONLY_DNS.lookup("localhost");
    }
}
