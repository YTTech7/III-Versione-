package controller;

import exception.*;
import model.*;
import persistence.PersistenceManager;
import service.*;
import view.ConsoleUI;

import java.io.IOException;
import java.time.format.DateTimeFormatter;
import java.util.List;

/**
 * FruitoreController V3 — controller front-end per i fruitori.
 *
 */
public class FruitoreController {

    private static final DateTimeFormatter DATE_FMT =
            DateTimeFormatter.ofPattern("dd/MM/yyyy");

    private final ConsoleUI          ui;
    private final FruitoreService    fruitoreService;
    private final IscrizioneService  iscrizioneService;
    private final ProposalService    proposalService;
    private final CategoryService    categoryService;
    private final PersistenceManager pm;

    /** Fruitore autenticato nella sessione corrente. null fuori sessione. */
    private Fruitore currentFruitore;

    public FruitoreController(ConsoleUI ui,
                               FruitoreService fruitoreService,
                               IscrizioneService iscrizioneService,
                               ProposalService proposalService,
                               CategoryService categoryService,
                               PersistenceManager pm) {
        assert ui               != null : "ConsoleUI must not be null";
        assert fruitoreService  != null : "FruitoreService must not be null";
        assert iscrizioneService != null : "IscrizioneService must not be null";
        assert proposalService  != null : "ProposalService must not be null";
        assert categoryService  != null : "CategoryService must not be null";
        assert pm               != null : "PersistenceManager must not be null";

        this.ui                = ui;
        this.fruitoreService   = fruitoreService;
        this.iscrizioneService = iscrizioneService;
        this.proposalService   = proposalService;
        this.categoryService   = categoryService;
        this.pm                = pm;
    }

    // ================================================================
    // UC-14 / UC-15 — LOGIN E REGISTRAZIONE
    // ================================================================

    /**
     * Gestisce il flusso di accesso del fruitore con menu esplicito.
     * @return true se il fruitore e' autenticato e pronto ad operare
     * @post se ritorna true: currentFruitore != null && !currentFruitore.isFirstLogin()
     */
    public boolean login() {
        ui.printTitle("Accesso Fruitore");
        ui.printMenu("Registrati", "Accedi");
        int scelta = ui.readInt("Scelta", 0, 2);

        if (scelta == 0) return false; // torna al menu ruoli

        if (scelta == 1) {
            // UC-14: REGISTRAZIONE
            // Le credenziali predefinite vengono usate internamente:
            // il fruitore non le vede ne' le digita.
            ui.printSection("Registrazione nuovo fruitore");
            Fruitore pending = fruitoreService.createPendingFruitore();
            return runRegistrazione(pending);
        }

        // UC-15: LOGIN CON CREDENZIALI PERSONALI
        ui.printSection("Accesso");
        String username = ui.readString("Username");
        String password = ui.readString("Password");

        try {
            Fruitore f = fruitoreService.authenticate(username, password);

            // Caso anomalo: registrazione precedentemente interrotta
            if (f.isFirstLogin()) {
                ui.printWarning("Registrazione precedentemente interrotta. Completala ora.");
                return runRegistrazione(f);
            }

            currentFruitore = f;
            ui.printSuccess("Benvenuto, " + f.getUsername() + "!");
            return true;

        } catch (AuthenticationException e) {
            ui.printError("Username o password non riconosciuti.");
            return false;
        }
    }

    /**
     * Raccoglie le credenziali personali e completa la registrazione.
     * Ripete finché lo username non è univoco e le password coincidono.
     *
     * @param pending fruitore in stato firstLogin=true
     * @return true se la registrazione è stata completata con successo
     */
    private boolean runRegistrazione(Fruitore pending) {
        ui.printSection("Registrazione — scegli le tue credenziali personali");
        while (true) {
            String newUser = ui.readString("Nuovo username");
            String newPass = ui.readString("Nuova password");
            String confirm = ui.readString("Conferma password");

            if (!newPass.equals(confirm)) {
                ui.printError("Le password non coincidono. Riprova.");
                continue;
            }
            try {
                fruitoreService.completeRegistration(pending, newUser, newPass);
                save();
                ui.printSuccess("Registrazione completata. Benvenuto, "
                        + pending.getUsername() + "!");
                currentFruitore = pending;
                return true;
            } catch (DuplicateUsernameException e) {
                ui.printError(e.getMessage()
                    + " Scegli uno username diverso.");
            }
        }
    }

    /** Chiude la sessione del fruitore corrente. */
    public void logout() {
        if (currentFruitore != null) {
            ui.printInfo("Sessione chiusa per: " + currentFruitore.getUsername());
            currentFruitore = null;
        }
    }

    /** @return il fruitore autenticato nella sessione corrente */
    public Fruitore getCurrentFruitore() { return currentFruitore; }

    // ================================================================
    // UC-16 — VISUALIZZAZIONE BACHECA
    // ================================================================

    /**
     * Mostra la bacheca delle proposte aperte, categoria per categoria.
     * Dalla specifica: "visualizzare il contenuto della bacheca,
     * categoria per categoria"
     */
    public void handleViewBacheca() {
        ui.printTitle("Bacheca Iniziative");

        List<Category> categorie = categoryService.getCategories();
        if (categorie.isEmpty()) {
            ui.printInfo("Nessuna categoria presente nel sistema.");
            return;
        }

        boolean almenoUnaPropostaVisibile = false;

        for (Category cat : categorie) {
            List<Proposal> proposte = proposalService.getBoardByCategory(cat.getName());

            ui.printSection("Categoria: " + cat.getName().toUpperCase());

            if (proposte.isEmpty()) {
                ui.printInfo("(nessuna proposta aperta)");
                ui.printBlank();
                continue;
            }

            almenoUnaPropostaVisibile = true;

            for (int i = 0; i < proposte.size(); i++) {
                Proposal p = proposte.get(i);
                int postiDisp = iscrizioneService.getPostiDisponibili(p);
                boolean giaIscritto = iscrizioneService.isIscritto(currentFruitore, p);

                ui.print(String.format("  [%d] %s%s",
                    i + 1,
                    p.getTitle(),
                    giaIscritto ? "  [GIA' ISCRITTO]" : ""));
                ui.print(String.format("      %-26s %s", "Data evento:",        p.getEventDateStr()));
                ui.print(String.format("      %-26s %s", "Ora:",
                    p.getTimeStr().isBlank() ? "—" : p.getTimeStr()));
                ui.print(String.format("      %-26s %s", "Luogo:",              p.getPlace()));
                ui.print(String.format("      %-26s %s", "Termine iscrizione:", p.getDeadlineStr()));
                ui.print(String.format("      %-26s %d / %s",
                    "Posti disponibili:",
                    postiDisp,
                    p.getParticipantsStr()));
                String quota = p.getQuota();
                ui.print(String.format("      %-26s %s",
                    "Quota individuale:",
                    quota.isBlank() ? "gratuito" : "euro " + quota));
                ui.printBlank();
            }
        }

        if (!almenoUnaPropostaVisibile) {
            ui.printInfo("La bacheca e' vuota: nessuna proposta aperta al momento.");
        }
    }

    // ================================================================
    // UC-17 — ISCRIZIONE A PROPOSTA
    // ================================================================

    /**
     * Gestisce il flusso di iscrizione a una proposta aperta.
     *
     * Il fruitore seleziona prima la categoria, poi la proposta.
     * Il sistema verifica le 4 regole di iscrizione e registra l'adesione.
     *
     * Dalla specifica: "aderire a una proposta aperta"
     */
    public void handleIscrizione() {
        ui.printTitle("Iscrizione a Proposta");

        // Seleziona categoria
        Category cat = pickCategoria();
        if (cat == null) return;

        // Recupera proposte aperte per quella categoria
        List<Proposal> proposte = proposalService.getBoardByCategory(cat.getName());
        if (proposte.isEmpty()) {
            ui.printInfo("Nessuna proposta aperta per la categoria '"
                + cat.getName() + "'.");
            return;
        }

        // Mostra proposte con posti e stato iscrizione
        ui.printSection("Proposte aperte — " + cat.getName().toUpperCase());
        for (int i = 0; i < proposte.size(); i++) {
            Proposal p = proposte.get(i);
            int posti = iscrizioneService.getPostiDisponibili(p);
            boolean iscritto = iscrizioneService.isIscritto(currentFruitore, p);

            ui.print(String.format("  [%d] %-35s | Posti: %d | %s",
                i + 1,
                p.getTitle(),
                posti,
                iscritto ? "GIA' ISCRITTO" : "disponibile"));
        }
        System.out.println("    [0] Annulla");

        int scelta = ui.readInt("Scelta", 0, proposte.size());
        if (scelta == 0) return;

        Proposal scelta_p = proposte.get(scelta - 1);

        // Mostra riepilogo della proposta selezionata
        ui.printBlank();
        printRiepilogoProposta(scelta_p);

        if (!ui.readConfirm("Confermi l'iscrizione a questa iniziativa?")) {
            ui.printInfo("Iscrizione annullata.");
            return;
        }

        // Tenta l'iscrizione — il service verifica tutte le regole
        try {
            iscrizioneService.iscriviAdProposta(currentFruitore, scelta_p);
            save();
            ui.printSuccess("Iscrizione confermata per: \"" + scelta_p.getTitle() + "\"");
            ui.printInfo("Riceverai una notifica nello spazio personale quando");
            ui.printInfo("le iscrizioni chiuderanno e l'evento sara' confermato o annullato.");

        } catch (IscrizioniChiuseException e) {
            ui.printError(e.getMessage());
        } catch (GiaIscrittoException e) {
            ui.printError(e.getMessage());
        } catch (PostiEsauritiException e) {
            ui.printError(e.getMessage());
        }
    }

    // ================================================================
    // UC-18 — VISUALIZZAZIONE SPAZIO PERSONALE
    // ================================================================

    /**
     * Mostra lo spazio personale del fruitore con tutte le notifiche ricevute.
     *
     * Le notifiche sono mostrate in ordine cronologico inverso (più recente
     * prima) e marcate come lette dopo la visualizzazione.
     *
     */
    public void handleSpazioPersonale() {
        ui.printTitle("Spazio Personale — " + currentFruitore.getUsername());

        List<Notification> notifiche = currentFruitore.getNotifications();

        if (notifiche.isEmpty()) {
            ui.printInfo("Nessuna notifica presente.");
            return;
        }

        ui.printInfo("Notifiche ricevute: " + notifiche.size());
        ui.printBlank();

        // Mostra in ordine inverso (più recente prima)
        for (int i = notifiche.size() - 1; i >= 0; i--) {
            Notification n = notifiche.get(i);
            int numeroVisualizzato = notifiche.size() - i; // 1 = più recente

            String statoLetta = n.isRead() ? "" : "  [NUOVA]";
            String tipoLabel  = n.getType() == Notification.Type.PROPOSTA_CONFERMATA
                              ? "[CONFERMATA]"
                              : "[ANNULLATA] ";

            ui.printThinSeparator();
            ui.print(String.format("  #%d  %s%s", numeroVisualizzato, tipoLabel, statoLetta));
            ui.print(String.format("  Ricevuta: %s alle %s",
                n.getReceivedAt().toLocalDate().format(DATE_FMT),
                n.getReceivedAt().toLocalTime().withSecond(0).toString()));
            ui.printBlank();

            // Mostra il testo su più righe (il messaggio può contenere \n)
            for (String riga : n.getMessage().split("\n")) {
                ui.print("  " + riga);
            }
            ui.printBlank();

            // Marca come letta dopo la visualizzazione
            if (!n.isRead()) {
                n.markAsRead();
            }
        }

        // Salva lo stato "letta" aggiornato
        save();

        ui.printThinSeparator();
        ui.printInfo("Per cancellare notifiche usa l'opzione 'Gestisci notifiche'.");
    }

    // ================================================================
    // UC-19 — CANCELLAZIONE NOTIFICA
    // ================================================================

    /**
     * Permette al fruitore di cancellare selettivamente le notifiche
     * dallo spazio personale.
     */
    public void handleCancellaNotifiche() {
        ui.printTitle("Gestisci Notifiche — " + currentFruitore.getUsername());

        List<Notification> notifiche = currentFruitore.getNotifications();

        if (notifiche.isEmpty()) {
            ui.printInfo("Nessuna notifica da cancellare.");
            return;
        }

        // Mostra lista con indici per la selezione
        // (ordine inverso: più recente = [1])
        ui.printInfo("Seleziona la notifica da cancellare:");
        ui.printBlank();

        // Costruisce lista parallela per mantenere la corrispondenza indice ↔ notifica
        // (l'utente vede 1..N con la più recente per prima)
        int n = notifiche.size();
        for (int i = 0; i < n; i++) {
            int indiceVisuale = i + 1;              // 1 = più recente
            Notification notif = notifiche.get(n - 1 - i); // scorrimento inverso
            String tipoLabel = notif.getType() == Notification.Type.PROPOSTA_CONFERMATA
                             ? "[CONF]" : "[ANNUL]";
            ui.print(String.format("  [%d] %s  %s  — %s",
                indiceVisuale,
                tipoLabel,
                notif.getReceivedAt().toLocalDate().format(DATE_FMT),
                trunca(notif.getMessage(), 50)));
        }
        System.out.println("    [0] Annulla");

        int scelta = ui.readInt("Scelta", 0, n);
        if (scelta == 0) {
            ui.printInfo("Operazione annullata.");
            return;
        }

        // Recupera la notifica selezionata (riconverte dall'ordine visuale)
        Notification daRimuovere = notifiche.get(n - scelta);

        // Mostra il messaggio completo e chiede conferma
        ui.printBlank();
        ui.printSection("Notifica selezionata:");
        for (String riga : daRimuovere.getMessage().split("\n")) {
            ui.print("  " + riga);
        }
        ui.printBlank();

        if (!ui.readConfirm("Confermi la cancellazione di questa notifica?")) {
            ui.printInfo("Cancellazione annullata.");
            return;
        }

        currentFruitore.removeNotification(daRimuovere);
        save();
        ui.printSuccess("Notifica cancellata.");
    }

    // ================================================================
    // HELPERS PRIVATI
    // ================================================================

    /**
     * Mostra un riepilogo compatto della proposta selezionata.
     * Usato prima di chiedere la conferma di iscrizione (UC-17).
     */
    private void printRiepilogoProposta(Proposal p) {
        ui.printSection("Riepilogo — " + p.getTitle());
        ui.print(String.format("  %-26s %s", "Categoria:",          p.getCategory().getName()));
        ui.print(String.format("  %-26s %s", "Data evento:",        p.getEventDateStr()));
        ui.print(String.format("  %-26s %s", "Ora:",
            p.getTimeStr().isBlank() ? "—" : p.getTimeStr()));
        ui.print(String.format("  %-26s %s", "Luogo:",              p.getPlace()));
        ui.print(String.format("  %-26s %s", "Termine iscrizione:", p.getDeadlineStr()));
        ui.print(String.format("  %-26s %d / %s",
            "Posti disponibili:",
            iscrizioneService.getPostiDisponibili(p),
            p.getParticipantsStr()));
        String quota = p.getQuota();
        ui.print(String.format("  %-26s %s", "Quota individuale:",
            quota.isBlank() ? "gratuito" : "euro " + quota));
        ui.printBlank();
    }

    /**
     * Selettore di categoria da console.
     *
     * @return la categoria scelta, o null se l'utente ha annullato
     */
    private Category pickCategoria() {
        List<Category> cats = categoryService.getCategories();
        if (cats.isEmpty()) {
            ui.printInfo("Nessuna categoria disponibile.");
            return null;
        }
        ui.printSection("Seleziona categoria");
        for (int i = 0; i < cats.size(); i++) {
            System.out.printf("    [%d] %s%n", i + 1, cats.get(i).getName());
        }
        System.out.println("    [0] Annulla");
        int scelta = ui.readInt("Scelta", 0, cats.size());
        return scelta == 0 ? null : cats.get(scelta - 1);
    }

    /**
     * Tronca una stringa a maxLen caratteri aggiungendo "..." se necessario.
     * Usata per mostrare anteprime delle notifiche nella lista.
     */
    private String trunca(String s, int maxLen) {
        if (s == null) return "";
        // prende solo la prima riga se il messaggio è multilinea
        String prima = s.split("\n")[0].trim();
        return prima.length() <= maxLen
            ? prima
            : prima.substring(0, maxLen - 3) + "...";
    }

    /** Salva lo stato su disco. Stesso pattern di ConfiguratorController. */
    private void save() {
        try {
            pm.save(ApplicationState.getInstance());
        } catch (IOException e) {
            ui.printError("Errore salvataggio: " + e.getMessage());
        }
    }
}