package io.vidocq.tools.dashboard.domain;

import java.util.ArrayList;
import java.util.List;

/**
 * The address ranges whose forwarding headers are believed: the reverse proxies in front of the dashboard, as a list
 * of CIDR ranges (an address alone is a /32 or a /128). Nobody is trusted when it is empty.
 */
public final class TrustedProxies {

    private record Range(byte[] network, int bits) {
        boolean contains(byte[] address) {
            if (address.length != network.length) {
                return false;
            }
            int whole = bits / 8;
            for (int i = 0; i < whole; i++) {
                if (address[i] != network[i]) {
                    return false;
                }
            }
            int rest = bits % 8;
            if (rest == 0) {
                return true;
            }
            int mask = 0xFF << (8 - rest);
            return (address[whole] & mask) == (network[whole] & mask);
        }
    }

    private final List<Range> ranges;

    private TrustedProxies(List<Range> ranges) {
        this.ranges = List.copyOf(ranges);
    }

    /** {@code 172.20.0.0/16, 127.0.0.1, fc00::/7}; a malformed entry throws: a typo must not change who is trusted. */
    public static TrustedProxies parse(String csv) {
        List<Range> ranges = new ArrayList<>();
        for (String entry : csv.split(",")) {
            String s = entry.strip();
            if (s.isEmpty()) {
                continue;
            }
            int slash = s.indexOf('/');
            byte[] network = ClientAddress.bytes(slash < 0 ? s : s.substring(0, slash));
            if (network == null) {
                throw new IllegalArgumentException("Not an IP address range: " + s);
            }
            int max = network.length * 8;
            int bits = max;
            if (slash >= 0) {
                try {
                    bits = Integer.parseInt(s.substring(slash + 1));
                } catch (NumberFormatException e) {
                    throw new IllegalArgumentException("Not an IP address range: " + s, e);
                }
                if (bits < 0 || bits > max) {
                    throw new IllegalArgumentException("Not an IP address range: " + s);
                }
            }
            ranges.add(new Range(network, bits));
        }
        return new TrustedProxies(ranges);
    }

    /** Whether {@code address} (an IP literal; anything else is no one's) is in one of the ranges. */
    public boolean contains(String address) {
        byte[] bytes = ClientAddress.bytes(address);
        return bytes != null && ranges.stream().anyMatch(r -> r.contains(bytes));
    }
}
