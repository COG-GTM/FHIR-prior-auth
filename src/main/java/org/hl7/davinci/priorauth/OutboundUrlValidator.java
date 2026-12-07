package org.hl7.davinci.priorauth;

import java.net.Inet4Address;
import java.net.Inet6Address;
import java.net.InetAddress;
import java.net.URI;
import java.net.URISyntaxException;
import java.net.UnknownHostException;
import java.util.Arrays;
import java.util.List;
import java.util.concurrent.TimeUnit;

import okhttp3.Dns;
import okhttp3.OkHttpClient;

/**
 * Validates URLs the server sends requests to on behalf of clients (such as
 * subscription rest-hook endpoints) so they cannot be used to reach loopback,
 * private, link-local or other non-public addresses.
 */
public final class OutboundUrlValidator {

    private static final String PUBLIC_HOST_REQUIRED = "Endpoint host must resolve to public addresses only";

    /** Resolves hosts and refuses any name that maps to a non-public address. */
    public static final Dns PUBLIC_ONLY_DNS = hostname -> {
        List<InetAddress> addresses = Dns.SYSTEM.lookup(hostname);
        for (InetAddress address : addresses) {
            if (!isPublicAddress(address))
                throw new UnknownHostException("Host " + hostname + " resolves to a non-public address");
        }
        return addresses;
    };

    private OutboundUrlValidator() {
    }

    /**
     * Check that the url is an absolute https URL whose host resolves only to
     * public addresses.
     *
     * @param url the URL to check
     * @throws IllegalArgumentException if the URL is not allowed
     */
    public static void validate(String url) {
        if (url == null || url.isEmpty())
            throw new IllegalArgumentException("Endpoint is required");

        URI uri;
        try {
            uri = new URI(url);
        } catch (URISyntaxException e) {
            throw new IllegalArgumentException("Endpoint is not a valid URL");
        }
        if (!"https".equalsIgnoreCase(uri.getScheme()))
            throw new IllegalArgumentException("Endpoint must use https");
        if (uri.getRawUserInfo() != null)
            throw new IllegalArgumentException("Endpoint must not contain user info");
        String host = uri.getHost();
        if (host == null || host.isEmpty())
            throw new IllegalArgumentException("Endpoint must include a host");
        if (uri.getPort() == 0 || uri.getPort() > 65535)
            throw new IllegalArgumentException("Endpoint port is not valid");
        if (host.startsWith("[") && host.endsWith("]"))
            host = host.substring(1, host.length() - 1);

        InetAddress[] addresses;
        try {
            addresses = InetAddress.getAllByName(host);
        } catch (UnknownHostException e) {
            throw new IllegalArgumentException(PUBLIC_HOST_REQUIRED);
        }
        for (InetAddress address : addresses) {
            if (!isPublicAddress(address))
                throw new IllegalArgumentException(PUBLIC_HOST_REQUIRED);
        }
    }

    /**
     * @return an OkHttpClient for requests to client-supplied URLs: it re-checks
     *         every resolved address at connect time and never follows redirects
     */
    public static OkHttpClient newClient() {
        return new OkHttpClient.Builder().dns(PUBLIC_ONLY_DNS).followRedirects(false).followSslRedirects(false)
                .connectTimeout(10, TimeUnit.SECONDS).readTimeout(30, TimeUnit.SECONDS)
                .writeTimeout(30, TimeUnit.SECONDS).callTimeout(60, TimeUnit.SECONDS).build();
    }

    /**
     * @param address the address to check
     * @return true if the address is a globally routable unicast address
     */
    public static boolean isPublicAddress(InetAddress address) {
        if (address.isAnyLocalAddress() || address.isLoopbackAddress() || address.isLinkLocalAddress()
                || address.isSiteLocalAddress() || address.isMulticastAddress())
            return false;

        byte[] b = address.getAddress();
        if (address instanceof Inet4Address)
            return isPublicIpv4(b);

        if (address instanceof Inet6Address) {
            int first = b[0] & 0xff;
            // Unique local fc00::/7
            if ((first & 0xfe) == 0xfc)
                return false;
            // Documentation 2001:db8::/32
            if (first == 0x20 && (b[1] & 0xff) == 0x01 && (b[2] & 0xff) == 0x0d && (b[3] & 0xff) == 0xb8)
                return false;
            // IPv4-compatible ::a.b.c.d and IPv4-mapped ::ffff:a.b.c.d
            boolean zeroPrefix = true;
            for (int i = 0; i < 10; i++)
                zeroPrefix &= b[i] == 0;
            if (zeroPrefix && ((b[10] == 0 && b[11] == 0) || ((b[10] & 0xff) == 0xff && (b[11] & 0xff) == 0xff)))
                return isPublicIpv4(Arrays.copyOfRange(b, 12, 16));
            // NAT64 well-known 64:ff9b::/96; other 64:ff9b: prefixes (e.g. local-use 64:ff9b:1::/48) are rejected
            if (first == 0x00 && (b[1] & 0xff) == 0x64 && (b[2] & 0xff) == 0xff && (b[3] & 0xff) == 0x9b) {
                for (int i = 4; i < 12; i++)
                    if (b[i] != 0)
                        return false;
                return isPublicIpv4(Arrays.copyOfRange(b, 12, 16));
            }
            // 6to4 2002::/16
            if (first == 0x20 && (b[1] & 0xff) == 0x02)
                return isPublicIpv4(Arrays.copyOfRange(b, 2, 6));
            return true;
        }
        return false;
    }

    private static boolean isPublicIpv4(byte[] b) {
        int a0 = b[0] & 0xff;
        int a1 = b[1] & 0xff;
        int a2 = b[2] & 0xff;
        if (a0 == 0 || a0 == 10 || a0 == 127 || a0 >= 224)
            return false;
        if (a0 == 100 && a1 >= 64 && a1 <= 127) // carrier-grade NAT
            return false;
        if (a0 == 169 && a1 == 254)
            return false;
        if (a0 == 172 && a1 >= 16 && a1 <= 31)
            return false;
        if (a0 == 192 && a1 == 168)
            return false;
        if (a0 == 192 && a1 == 0 && (a2 == 0 || a2 == 2)) // IETF protocol assignments, TEST-NET-1
            return false;
        if (a0 == 198 && (a1 == 18 || a1 == 19)) // benchmarking
            return false;
        if (a0 == 198 && a1 == 51 && a2 == 100) // TEST-NET-2
            return false;
        if (a0 == 203 && a1 == 0 && a2 == 113) // TEST-NET-3
            return false;
        return true;
    }
}
