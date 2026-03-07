package service;

import model.*;
import persistence.PersistenceManager;

import java.io.IOException;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.List;

/**
 * StatoPropostaService — gestisce i passaggi di stato automatici delle
 * proposte al momento dell'avvio dell'applicazione (UC-20, V3).
 *
 * TRIGGER (dalla specifica):
 *   "Allo scadere della mezzanotte (ore 24.00) del 'Termine ultimo di iscrizione',
 *   una proposta aperta viene tolta dalla bacheca."
 *   "Se l'applicazione non fosse in esecuzione alle ore 24.00, essa dovrà
 *   provvedere a togliere la proposta dalla bacheca al primo avvio successivo
 *   alle ore 24.00 (qualsiasi sia l'utente che effettua il login)."
 *
 * Implementazione:
 *   eseguiTransizioniMezzanotte() viene chiamato da Main.java ad ogni login,
 *   prima di aprire qualsiasi menu. Confronta le date con LocalDate.now():
 *   se il termine di iscrizione è strettamente PRIMA di oggi, la proposta
 *   è scaduta e va transitata.
 *
 * TRANSIZIONI GESTITE:
 *
 *   1. APERTA → CONFERMATA
 *      Condizione: termineIscrizione < oggi
 *                  E iscritti == Numero di partecipanti
 *      Effetto: genera notifica di conferma per ogni iscritto (via NotificaService)
 *
 *   2. APERTA → ANNULLATA
 *      Condizione: termineIscrizione < oggi
 *                  E iscritti < Numero di partecipanti
 *      Effetto: genera notifica di annullamento per ogni iscritto (via NotificaService)
 *
 *   3. CONFERMATA → CONCLUSA
 *      Condizione: dataConclusivaGiorno < oggi
 *                  (specifica: "il giorno successivo a quello indicato nel
 *                  campo 'Data conclusiva'")
 *      Effetto: nessuna notifica (la specifica non la prevede per CONCLUSA)
 *
 * PERSISTENZA:
 *   Dopo aver eseguito tutte le transizioni, se almeno una proposta è cambiata
 *   stato, viene chiamato PersistenceManager.save() per persistere i cambiamenti.
 *
 * Invariante: state != null && notificaService != null && pm != null
 */
public class StatoPropostaService {

    private static final DateTimeFormatter DATE_FMT =
            DateTimeFormatter.ofPattern("dd/MM/yyyy");

    private final ApplicationState state;
    private final NotificaService  notificaService;
    private final PersistenceManager pm;

    /**
     * @pre state != null
     * @pre notificaService != null
     * @pre pm != null
     */
    public StatoPropostaService(ApplicationState state,
                                NotificaService notificaService,
                                PersistenceManager pm) {
        assert state           != null : "ApplicationState must not be null";
        assert notificaService != null : "NotificaService must not be null";
        assert pm              != null : "PersistenceManager must not be null";
        this.state           = state;
        this.notificaService = notificaService;
        this.pm              = pm;
    }

    // ================================================================
    // UC-20: ESECUZIONE TRANSIZIONI MEZZANOTTE
    // ================================================================

    /**
     * Punto di ingresso principale — chiamato ad ogni login (qualsiasi ruolo).
     *
     * Scorre tutte le proposte in ApplicationState e applica le transizioni
     * di stato necessarie in base alla data corrente.
     * Se almeno una proposta è transitata, salva lo stato su disco.
     *
     * @return un riepilogo delle transizioni eseguite (può essere vuoto se
     *         nessuna proposta ha cambiato stato). Utile per il log in UI.
     */
    public List<String> eseguiTransizioniMezzanotte() {

        LocalDate oggi = LocalDate.now();
        List<String> log = new ArrayList<>();
        boolean modifiche = false;

        // Itera su una copia per sicurezza (anche se non modifichiamo la lista)
        List<Proposal> proposte = new ArrayList<>(state.getProposals());

        for (Proposal p : proposte) {

            switch (p.getState()) {

                case APERTA -> {
                    boolean transitata = gestisciPropostaAperta(p, oggi, log);
                    if (transitata) modifiche = true;
                }

                case CONFERMATA -> {
                    boolean transitata = gestisciPropostaConfermata(p, oggi, log);
                    if (transitata) modifiche = true;
                }

                // Gli altri stati (VALIDA, ANNULLATA, CONCLUSA, RITIRATA)
                // non richiedono transizioni automatiche
                default -> { /* nessuna azione */ }
            }
        }

        // Salva solo se c'è stato almeno un cambio di stato
        if (modifiche) {
            try {
                pm.save(state);
                log.add("[sistema] Stato salvato su disco dopo le transizioni.");
            } catch (IOException e) {
                log.add("[ERRORE] Impossibile salvare lo stato: " + e.getMessage());
            }
        }

        return log;
    }

    // ================================================================
    // GESTIONE PROPOSTA APERTA
    // ================================================================

    /**
     * Valuta se una proposta APERTA deve transitare a CONFERMATA o ANNULLATA.
     *
     * Condizione di scadenza: termineIscrizione < oggi
     *   (cioè il giorno del termine è già passato — le iscrizioni erano
     *    aperte fino alle 23:59 di quel giorno)
     *
     * @param p    proposta da valutare (stato APERTA)
     * @param oggi data corrente
     * @param log  lista a cui aggiungere messaggi di log
     * @return true se la proposta ha cambiato stato
     */
    private boolean gestisciPropostaAperta(Proposal p,
                                           LocalDate oggi,
                                           List<String> log) {

        LocalDate termine = parseData(p.getDeadlineStr());
        if (termine == null) {
            log.add("[ATTENZIONE] Proposta '" + p.getTitle()
                + "': campo 'Termine ultimo di iscrizione' non valido, saltata.");
            return false;
        }

        // Il termine non è ancora scaduto — nessuna azione
        if (!oggi.isAfter(termine)) return false;

        // Termine scaduto: confronta iscritti con numero di partecipanti
        int iscritti   = p.getRegistrationCount();
        int necessari  = parseIntero(p.getParticipantsStr());

        if (necessari < 0) {
            log.add("[ATTENZIONE] Proposta '" + p.getTitle()
                + "': campo 'Numero di partecipanti' non valido, saltata.");
            return false;
        }

        if (iscritti >= necessari) {
            // ── CONFERMATA ────────────────────────────────────────────
            p.transitionTo(ProposalState.CONFERMATA, oggi);
            notificaService.notificaConferma(p);
            log.add("[✓] \"" + p.getTitle() + "\": APERTA → CONFERMATA"
                + " (" + iscritti + "/" + necessari + " partecipanti)"
                + " — notifiche inviate a " + iscritti + " iscritti.");

        } else {
            // ── ANNULLATA ─────────────────────────────────────────────
            p.transitionTo(ProposalState.ANNULLATA, oggi);
            notificaService.notificaAnnullamento(p);
            log.add("[✗] \"" + p.getTitle() + "\": APERTA → ANNULLATA"
                + " (" + iscritti + "/" + necessari + " partecipanti insufficienti)"
                + " — notifiche inviate a " + iscritti + " iscritti.");
        }

        return true;
    }

    // ================================================================
    // GESTIONE PROPOSTA CONFERMATA
    // ================================================================

    /**
     * Valuta se una proposta CONFERMATA deve transitare a CONCLUSA.
     *
     * Dalla specifica: "Una proposta passa dallo stato confermata allo stato
     * conclusa il giorno successivo a quello indicato nel campo 'Data conclusiva'."
     *
     * Condizione: dataConclusivaGiorno < oggi
     *   (cioè la data conclusiva è già passata — l'evento si è concluso ieri)
     *
     * Se il campo "Data conclusiva" non è presente o non è valido, si usa
     * il campo "Data" (data dell'evento singolo) come fallback.
     *
     * @param p    proposta da valutare (stato CONFERMATA)
     * @param oggi data corrente
     * @param log  lista a cui aggiungere messaggi di log
     * @return true se la proposta ha cambiato stato
     */
    private boolean gestisciPropostaConfermata(Proposal p,
                                               LocalDate oggi,
                                               List<String> log) {

        // Usa "Data conclusiva" se presente, altrimenti "Data" come fallback
        String rawDataConc = p.getFieldValues().getOrDefault("Data conclusiva", "");
        LocalDate dataConc = parseData(rawDataConc);

        if (dataConc == null) {
            // Fallback: usa la data dell'evento
            dataConc = parseData(p.getEventDateStr());
        }

        if (dataConc == null) {
            log.add("[ATTENZIONE] Proposta '" + p.getTitle()
                + "': nessuna data conclusiva valida trovata, saltata.");
            return false;
        }

        // La proposta diventa CONCLUSA il giorno SUCCESSIVO alla data conclusiva
        if (!oggi.isAfter(dataConc)) return false;

        p.transitionTo(ProposalState.CONCLUSA, oggi);
        log.add("[✓] \"" + p.getTitle() + "\": CONFERMATA → CONCLUSA"
            + " (data conclusiva: " + fmt(dataConc) + ").");

        // Nessuna notifica per CONCLUSA (la specifica non la prevede)
        return true;
    }

    // ================================================================
    // UTILITY
    // ================================================================

    /**
     * Parsa una stringa data nel formato dd/MM/yyyy.
     *
     * @param raw stringa da parsare
     * @return LocalDate corrispondente, o null se non valida
     */
    private LocalDate parseData(String raw) {
        if (raw == null || raw.isBlank()) return null;
        try {
            return LocalDate.parse(raw.trim(), DATE_FMT);
        } catch (DateTimeParseException e) {
            return null;
        }
    }

    /**
     * Parsa una stringa intera.
     *
     * @param raw stringa da parsare
     * @return valore intero, o -1 se non valida
     */
    private int parseIntero(String raw) {
        if (raw == null || raw.isBlank()) return -1;
        try {
            return Integer.parseInt(raw.trim());
        } catch (NumberFormatException e) {
            return -1;
        }
    }

    private String fmt(LocalDate d) {
        return d.format(DATE_FMT);
    }
}