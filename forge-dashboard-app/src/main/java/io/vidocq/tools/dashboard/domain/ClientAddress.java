package io.vidocq.tools.dashboard.domain;

import java.net.InetAddress;
import java.net.UnknownHostException;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.List;

/**
 * The address of the person at the other end of a request. Behind a reverse proxy the socket's peer is the proxy;
 * the client's address is in {@code X-Forwarded-For}, which the client can write too: only what a trusted proxy
 * appended is believed, so the list is read from its end, past our own hops. Nothing here resolves a name: a header
 * that is not an IP literal is no address.
 */
public final class ClientAddress {

    private ClientAddress() {
    }

    /**
     * @param remote       the socket's peer
     * @param forwardedFor the lines of {@code X-Forwarded-For}
     * @param realIp       {@code X-Real-IP}, null when absent
     * @return the client's address, in one form per address; the peer itself when no proxy says better
     */
    public static String resolve(String remote, List<String> forwardedFor, String realIp, TrustedProxies trusted) {
        String peer = text(remote);
        if (!trusted.contains(remote)) {
            return peer;
        }
        List<String> hops = new ArrayList<>();
        for (String line : forwardedFor) {
            for (String hop : line.split(",")) {
                if (!hop.isBlank()) {
                    hops.add(hop.strip());
                }
            }
        }
        if (hops.isEmpty()) {
            return bytes(realIp) == null ? peer : text(realIp);
        }
        for (int i = hops.size() - 1; i >= 0; i--) {
            String hop = hops.get(i);
            if (bytes(hop) == null) {
                return peer;
            }
            if (!trusted.contains(hop)) {
                return text(hop);
            }
        }
        return text(hops.getFirst());
    }

    /**
     * What decides whether an address changed: an IPv4 address whole, an IPv6 one by its /64 (the end of it changes by
     * itself, with the privacy extensions), an IPv4-mapped IPv6 as its IPv4. Not an address: the text itself.
     */
    public static String network(String address) {
        byte[] bytes = bytes(address);
        if (bytes == null) {
            return address;
        }
        return bytes.length == 4 ? "v4:" + text(address) : "v6:" + HexFormat.of().formatHex(bytes, 0, 8);
    }

    /** The bytes of an IP literal (an IPv4-mapped IPv6 gives its 4 bytes); null for anything else, with no lookup. */
    static byte[] bytes(String literal) {
        if (literal == null || literal.isBlank() || literal.length() > 45) {
            return null;
        }
        try {
            return InetAddress.ofLiteral(literal.strip()).getAddress();
        } catch (IllegalArgumentException e) {
            return null;
        }
    }

    /** One written form per address (IPv6 in full, no scope); the text itself when it is no address. */
    private static String text(String literal) {
        byte[] bytes = bytes(literal);
        if (bytes == null) {
            return literal;
        }
        try {
            return InetAddress.getByAddress(bytes).getHostAddress();
        } catch (UnknownHostException e) {
            return literal;
        }
    }
}
