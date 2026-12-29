package io.vidocq.tools.dashboard.ui;

import com.vaadin.flow.component.Component;
import com.vaadin.flow.component.grid.Grid;
import io.vidocq.tools.dashboard.store.LoginAddress;
import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.util.List;
import java.util.Locale;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.assertEquals;

/** The window of the administrators: one row per address an account came from, the dates in UTC. */
class AddressesDialogTest {

    private static AddressesDialog dialog(List<LoginAddress> lines) {
        return TestUi.get(Locale.FRENCH, () -> new AddressesDialog(lines));
    }

    private static LoginAddress line(String login, String address, String first, String last) {
        LoginAddress l = new LoginAddress(login, address, address, Instant.parse(first));
        l.setLastSeen(Instant.parse(last));
        return l;
    }

    @SuppressWarnings("unchecked")
    private static Grid<LoginAddress> grid(AddressesDialog dialog) {
        return (Grid<LoginAddress>) descendants(dialog).filter(Grid.class::isInstance).findFirst().orElseThrow();
    }

    private static Stream<Component> descendants(Component root) {
        return Stream.concat(Stream.of(root), root.getChildren().flatMap(AddressesDialogTest::descendants));
    }

    @Test
    void oneRowPerAddressWithItsAccountAndDates() {
        AddressesDialog dialog = dialog(List.of(
                line("yann", "203.0.113.9", "2026-12-29T09:00:00Z", "2026-12-29T10:30:00Z")));

        Grid<LoginAddress> grid = grid(dialog);
        assertEquals(List.of("Compte", "Adresse", "Vue la première fois", "Vue pour la dernière fois"),
                grid.getColumns().stream().map(c -> c.getHeaderText()).toList());
        assertEquals(1, grid.getListDataView().getItemCount());
        assertEquals(List.of("yann", "203.0.113.9", "2026-12-29 09:00 UTC", "2026-12-29 10:30 UTC"),
                AddressesDialog.cells(grid.getListDataView().getItems().findFirst().orElseThrow()));
    }

    @Test
    void anEmptyLogSaysSo() {
        assertEquals("Aucune adresse enregistrée pour l'instant.", grid(dialog(List.of())).getEmptyStateText());
    }
}
