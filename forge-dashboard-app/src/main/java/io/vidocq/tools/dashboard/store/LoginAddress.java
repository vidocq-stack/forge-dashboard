package io.vidocq.tools.dashboard.store;

import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.time.Instant;

/**
 * An address an account came from: the full address as seen, its {@code network} (what is compared to tell a change:
 * the whole IPv4, the /64 of an IPv6), the first time it was seen and the last. Personal data: see {@code
 * V4__login_address.sql}.
 */
@Entity
@Table(name = "login_address")
public class LoginAddress {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    private String login;
    private String address;
    private String network;
    private Instant firstSeen;
    private Instant lastSeen;

    public LoginAddress() {
    }

    public LoginAddress(String login, String address, String network, Instant seen) {
        this.login = login;
        this.address = address;
        this.network = network;
        this.firstSeen = seen;
        this.lastSeen = seen;
    }

    public Long getId() { return id; }
    public void setId(Long id) { this.id = id; }
    public String getLogin() { return login; }
    public void setLogin(String login) { this.login = login; }
    public String getAddress() { return address; }
    public void setAddress(String address) { this.address = address; }
    public String getNetwork() { return network; }
    public void setNetwork(String network) { this.network = network; }
    public Instant getFirstSeen() { return firstSeen; }
    public void setFirstSeen(Instant firstSeen) { this.firstSeen = firstSeen; }
    public Instant getLastSeen() { return lastSeen; }
    public void setLastSeen(Instant lastSeen) { this.lastSeen = lastSeen; }

    /** Never the address nor the account: a log line that prints an entity must not carry them. */
    @Override
    public String toString() {
        return "LoginAddress[id=" + id + "]";
    }
}
