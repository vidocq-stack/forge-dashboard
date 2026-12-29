package io.vidocq.tools.dashboard.auth;

import io.vidocq.tools.dashboard.domain.ClientAddress;
import io.vidocq.tools.dashboard.store.LoginAddress;
import io.vidocq.tools.dashboard.store.LoginAddressRepository;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;

import java.time.Duration;
import java.time.Instant;
import java.util.Comparator;
import java.util.List;

/**
 * Who came from which address: a line when an account's address changes, with the date; the address it has now keeps
 * « last seen » moving, so that the log says until when an address served. The addresses are personal data: only the
 * administrators read them, and nothing here writes one to a log.
 */
@ApplicationScoped
public class LoginAddresses {

    /** « Last seen » moves at most this often: the table is not hit on every request. */
    static final Duration REFRESH = Duration.ofMinutes(10);

    /** What is not seen for this long is deleted (see {@code StatsQueries#purgeAddresses}). */
    public static final Duration RETENTION = Duration.ofDays(183);

    private final Object turn = new Object();

    @Inject
    LoginAddressRepository lines;

    /**
     * Notes that {@code login} came from {@code address} at {@code now}.
     *
     * @return true when it is a change: a new line was written
     */
    public boolean seen(String login, String address, Instant now) {
        String network = ClientAddress.network(address);
        synchronized (turn) {
            List<LoginAddress> mine = lines.findByLoginOrderByIdDesc(login);
            LoginAddress latest = mine.isEmpty() ? null : mine.getFirst();
            if (latest == null || !network.equals(latest.getNetwork())) {
                lines.save(new LoginAddress(login, address, network, now));
                return true;
            }
            if (latest.getLastSeen().plus(REFRESH).isBefore(now)) {
                latest.setLastSeen(now);
                lines.save(latest);
            }
            return false;
        }
    }

    /** Every line, the latest seen first; empty unless {@code by} is an administrator. */
    public List<LoginAddress> list(DashboardUser by) {
        if (by == null || !by.admin()) {
            return List.of();
        }
        return lines.findAll().sorted(Comparator.comparing(LoginAddress::getLastSeen).reversed()
                .thenComparing(Comparator.comparing(LoginAddress::getId).reversed())).toList();
    }
}
