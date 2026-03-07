package it.unibs.principale;

import controller.ConfiguratorController;
import controller.FruitoreController;
import model.ApplicationState;
import persistence.PersistenceManager;
import service.*;
import view.ConsoleUI;

import java.io.IOException;
import java.util.List;

/**
 * Main V3 — punto di ingresso dell'applicazione.
 *
 * Rispetto alla V2 aggiunge:
 *   1. Scelta del ruolo all'avvio: Configuratore o Fruitore
 *   2. Istanziazione dei nuovi service V3:
 *        FruitoreService, IscrizioneService, NotificaService, StatoPropostaService
 *   3. Chiamata a StatoPropostaService.eseguiTransizioniMezzanotte() ad ogni login
 *      (qualsiasi ruolo) — implementa il requisito "al primo avvio successivo alle 24.00"
 *   4. Menu sessione fruitore separato dal menu configuratore
 *   5. Menu configuratore arricchito con "Archivio proposte" (UC-21)
 */
public class Main {

    public static void main(String[] args) {

        ConsoleUI        ui = new ConsoleUI();
        PersistenceManager pm = new PersistenceManager();

        // ── Caricamento stato da disco ────────────────────────────────
        try {
            ApplicationState loaded = pm.load();
            if (loaded != null) {
                ApplicationState.setInstance(loaded);
                ui.printInfo("Stato precedente caricato da disco.");
            } else {
                ui.printInfo("Nessuno stato salvato. Primo avvio.");
            }
        } catch (IOException | ClassNotFoundException e) {
            ui.printError("Impossibile caricare lo stato: " + e.getMessage());
            ui.printWarning("Possibile incompatibilita' con versione precedente.");
            ui.printWarning("Cancella il file 'appstate.dat' e riavvia per ripartire da zero.");
            return;
        }

        ApplicationState state = ApplicationState.getInstance();

        // ── Wiring service layer ──────────────────────────────────────
        AuthService          authService      = new AuthService(state);
        ConfigurationService configService    = new ConfigurationService(state);
        FieldService         fieldService     = new FieldService(state);
        CategoryService      categoryService  = new CategoryService(state);
        ProposalService      proposalService  = new ProposalService(state);
        FruitoreService      fruitoreService  = new FruitoreService(state);
        IscrizioneService    iscrizioneService = new IscrizioneService(state);
        NotificaService      notificaService  = new NotificaService(state);
        StatoPropostaService statoService     = new StatoPropostaService(
                                                    state, notificaService, pm);

        // ── Wiring controller layer ───────────────────────────────────
        ConfiguratorController configuratorController = new ConfiguratorController(
                ui, authService, configService, fieldService,
                categoryService, proposalService, pm);

        FruitoreController fruitoreController = new FruitoreController(
                ui, fruitoreService, iscrizioneService,
                proposalService, categoryService, pm);

        // ── Loop principale ───────────────────────────────────────────
        boolean running = true;
        while (running) {
            ui.printTitle("Sistema Gestione Iniziative Ricreative — Versione 3");
            ui.printMenu("Accedi come Configuratore", "Accedi come Fruitore");
            int ruolo = ui.readInt("Scelta", 0, 2);

            if (ruolo == 0) {
                ui.printTitle("Arrivederci!");
                break;
            }

            if (ruolo == 1) {
                // ── SESSIONE CONFIGURATORE ────────────────────────────
                if (!configuratorController.login()) {
                    ui.printError("Accesso non riuscito.");
                    continue;
                }

                // Loop bloccante campi base (solo primo avvio)
                while (!configuratorController.initBaseFieldsIfNeeded()) {
                    ui.printError("Non e' possibile avviare il programma senza definire i campi base.");
                    if (!ui.readConfirm("Vuoi definirli ora?")) {
                        configuratorController.logout();
                        running = false;
                        break;
                    }
                }
                if (!running) break;

                // Transizioni mezzanotte — eseguite ad ogni login
                eseguiTransizioniEMostraLog(statoService, ui);

                // Menu sessione configuratore
                boolean sessioneAttiva = true;
                while (sessioneAttiva) {
                    ui.printTitle("Menu Configuratore — "
                        + configuratorController.getCurrentConfigurator().getUsername());
                    ui.printMenu(
                        "Gestione Campi Comuni",
                        "Gestione Categorie",
                        "Visualizza categorie e campi",
                        "Crea nuova proposta",
                        "Visualizza bacheca",
                        "Archivio proposte"
                    );
                    switch (ui.readInt("Scelta", 0, 6)) {
                        case 1 -> configuratorController.manageCommonFields();
                        case 2 -> configuratorController.manageCategories();
                        case 3 -> configuratorController.viewAllCategories();
                        case 4 -> configuratorController.handleCreateProposal();
                        case 5 -> configuratorController.handleViewBoard();
                        case 6 -> configuratorController.handleViewArchive();
                        case 0 -> {
                            configuratorController.logout();
                            sessioneAttiva = false;
                        }
                    }
                }

            } else {
                // ── SESSIONE FRUITORE ─────────────────────────────────
                if (!fruitoreController.login()) {
                    ui.printError("Accesso non riuscito.");
                    continue;
                }

                // Transizioni mezzanotte — eseguite ad ogni login (qualsiasi ruolo)
                eseguiTransizioniEMostraLog(statoService, ui);

                // Menu sessione fruitore
                boolean sessioneAttiva = true;
                while (sessioneAttiva) {
                    ui.printTitle("Menu Fruitore — "
                        + fruitoreController.getCurrentFruitore().getUsername());
                    ui.printMenu(
                        "Visualizza bacheca",
                        "Iscriviti a una proposta",
                        "Spazio personale (notifiche)",
                        "Gestisci notifiche"
                    );
                    switch (ui.readInt("Scelta", 0, 4)) {
                        case 1 -> fruitoreController.handleViewBacheca();
                        case 2 -> fruitoreController.handleIscrizione();
                        case 3 -> fruitoreController.handleSpazioPersonale();
                        case 4 -> fruitoreController.handleCancellaNotifiche();
                        case 0 -> {
                            fruitoreController.logout();
                            sessioneAttiva = false;
                        }
                    }
                }
            }
        }

        ui.printTitle("Arrivederci!");
    }

    // ----------------------------------------------------------------
    // Utility privata
    // ----------------------------------------------------------------

    /**
     * Esegue le transizioni di stato automatiche e mostra i messaggi
     * di log all'utente solo se almeno una proposta ha cambiato stato.
     *
     * Chiamato ad ogni login, prima di aprire qualsiasi menu.
     * Implementa il requisito della specifica:
     * "al primo avvio successivo alle ore 24.00 (qualsiasi sia
     * l'utente che effettua il login)"
     */
    private static void eseguiTransizioniEMostraLog(StatoPropostaService statoService,
                                                     ConsoleUI ui) {
        List<String> log = statoService.eseguiTransizioniMezzanotte();

        // Mostra il log solo se ci sono state transizioni (non spam ad ogni login)
        boolean haTransizioni = log.stream()
                .anyMatch(r -> r.startsWith("[✓]") || r.startsWith("[✗]"));

        if (haTransizioni) {
            ui.printSection("Aggiornamento automatico proposte");
            log.forEach(ui::printInfo);
            ui.printBlank();
        }
    }
}