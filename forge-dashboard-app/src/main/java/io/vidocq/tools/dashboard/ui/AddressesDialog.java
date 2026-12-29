package io.vidocq.tools.dashboard.ui;

import com.vaadin.flow.component.button.Button;
import com.vaadin.flow.component.dialog.Dialog;
import com.vaadin.flow.component.grid.Grid;
import com.vaadin.flow.component.grid.GridVariant;
import io.vidocq.tools.dashboard.i18n.Messages;
import io.vidocq.tools.dashboard.store.LoginAddress;

import java.time.Instant;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Locale;

/**
 * The addresses accounts came from, for the administrators: one row per address, the latest seen first. The caller
 * has already checked that the user is an administrator ({@code LoginAddresses.list} answers nobody else).
 */
final class AddressesDialog extends Dialog {

    private static final DateTimeFormatter DATE = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm 'UTC'", Locale.ROOT)
            .withZone(ZoneOffset.UTC);

    AddressesDialog(List<LoginAddress> lines) {
        Messages messages = Texts.current();
        setHeaderTitle(messages.text("addresses.title"));
        setWidth("min(900px, 95vw)");

        Grid<LoginAddress> grid = new Grid<>();
        grid.addThemeVariants(GridVariant.LUMO_COMPACT, GridVariant.LUMO_NO_BORDER);
        String[] headers = {messages.text("addresses.account"), messages.text("addresses.address"),
                messages.text("addresses.firstSeen"), messages.text("addresses.lastSeen")};
        for (int i = 0; i < headers.length; i++) {
            int column = i;
            grid.addColumn(l -> cells(l).get(column)).setHeader(headers[i]).setAutoWidth(true);
        }
        grid.setItems(lines);
        grid.setEmptyStateText(messages.text("addresses.empty"));
        add(grid);

        getFooter().add(new Button(messages.text("addresses.close"), e -> close()));
    }

    /** What a row shows: account, address, first and last seen. */
    static List<String> cells(LoginAddress l) {
        return List.of(l.getLogin(), l.getAddress(), date(l.getFirstSeen()), date(l.getLastSeen()));
    }

    private static String date(Instant at) {
        return DATE.format(at);
    }
}
