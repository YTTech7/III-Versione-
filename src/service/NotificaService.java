package service;

import model.*;

import java.time.format.DateTimeFormatter;
import java.util.List;

/**
 * NotificaService — costruisce i testi delle notifiche e le consegna
 * negli spazi personali dei fruitori destinatari (V3).
 *
 * Responsabilità (singola):
 *   - Costruire il messaggio leggibile per ogni tipo di evento
 *   - Creare l'oggetto Notification con tipo e messaggio corretti
 *   - Consegnare la notifica a ogni fruitore iscritto alla proposta
 *
 * NON si occupa di:
 *   - Decidere quando generare notifiche (responsabilità di StatoPropostaService)
 *   - Cambiare stati delle proposte (responsabilità di StatoPropostaService)
 *   - Persistenza (responsabilità del chiamante tramite PersistenceManager)
 *
 * CONTENUTO NOTIFICHE (dalla specifica V3):
 *
 *   PROPOSTA CONFERMATA:
 *     "gli aderenti ricevono un promemoria relativo a data, ora e luogo
 *     dell'evento nonché all'eventuale importo dovuto."
 *
 *   PROPOSTA ANNULLATA:
 *     "ogni iscritto all'iniziativa viene avvisato della cancellazione"
 *
 * Invariante: state != null
 */
public class NotificaService {

    private static final DateTimeFormatter DATE_FMT =
            DateTimeFormatter.ofPattern("dd/MM/yyyy");

    private final ApplicationState state;

    /** @pre state != null */
    public NotificaService(ApplicationState state) {
        assert state != null : "NotificaService requires a non-null ApplicationState";
        this.state = state;
    }

    // ================================================================
    // NOTIFICA — PROPOSTA CONFERMATA
    // ================================================================

    /**
     * Genera e consegna la notifica di conferma a tutti i fruitori
     * iscritti alla proposta.
     *
     * Il messaggio include:
     *   - titolo dell'iniziativa
     *   - data e ora dell'evento
     *   - luogo
     *   - quota individuale (solo se presente)
     *
     * @param proposal la proposta appena passata a CONFERMATA
     * @pre proposal != null
     * @pre proposal.getState() == ProposalState.CONFERMATA
     * @post ogni fruitore iscritto ha ricevuto una notifica PROPOSTA_CONFERMATA
     */
    public void notificaConferma(Proposal proposal) {
        assert proposal != null : "Proposal must not be null";
        assert proposal.getState() == ProposalState.CONFERMATA
            : "notificaConferma chiamato su proposta non CONFERMATA: " + proposal.getState();

        String message = buildMessaggioConferma(proposal);

        consegnaATuttiGliIscritti(
            proposal,
            Notification.Type.PROPOSTA_CONFERMATA,
            message
        );
    }

    // ================================================================
    // NOTIFICA — PROPOSTA ANNULLATA
    // ================================================================

    /**
     * Genera e consegna la notifica di annullamento a tutti i fruitori
     * iscritti alla proposta.
     *
     * @param proposal la proposta appena passata a ANNULLATA
     * @pre proposal != null
     * @pre proposal.getState() == ProposalState.ANNULLATA
     * @post ogni fruitore iscritto ha ricevuto una notifica PROPOSTA_ANNULLATA
     */
    public void notificaAnnullamento(Proposal proposal) {
        assert proposal != null : "Proposal must not be null";
        assert proposal.getState() == ProposalState.ANNULLATA
            : "notificaAnnullamento chiamato su proposta non ANNULLATA: " + proposal.getState();

        String message = buildMessaggioAnnullamento(proposal);

        consegnaATuttiGliIscritti(
            proposal,
            Notification.Type.PROPOSTA_ANNULLATA,
            message
        );
    }

    // ================================================================
    // COSTRUZIONE MESSAGGI
    // ================================================================

    /**
     * Costruisce il testo della notifica di conferma.
     *
     * Formato:
     *   L'iniziativa "[Titolo]" e' CONFERMATA!
     *   Data:  gg/mm/aaaa
     *   Ora:   hh:mm          (se presente)
     *   Luogo: ...
     *   Quota: € X.XX         (se presente)
     */
    private String buildMessaggioConferma(Proposal p) {
        StringBuilder sb = new StringBuilder();
        sb.append("L'iniziativa \"").append(p.getTitle()).append("\" e' CONFERMATA!\n");

        // Data evento — sempre presente (campo obbligatorio)
        sb.append("  Data:  ").append(formatData(p.getEventDateStr())).append("\n");

        // Ora — facoltativa
        String ora = p.getTimeStr();
        if (!ora.isBlank()) {
            sb.append("  Ora:   ").append(ora).append("\n");
        }

        // Luogo — sempre presente (campo obbligatorio)
        sb.append("  Luogo: ").append(p.getPlace()).append("\n");

        // Data conclusiva — facoltativa, utile come promemoria
        String dataConc = p.getFieldValues().getOrDefault("Data conclusiva", "");
        if (!dataConc.isBlank()) {
            sb.append("  Fine:  ").append(formatData(dataConc)).append("\n");
        }

        // Quota — facoltativa (solo se presente e non zero)
        String quota = p.getQuota();
        if (!quota.isBlank() && !quota.equals("0") && !quota.equals("0.0")) {
            sb.append("  Quota: euro ").append(quota).append("\n");
        }

        return sb.toString().trim();
    }

    /**
     * Costruisce il testo della notifica di annullamento.
     *
     * Formato:
     *   L'iniziativa "[Titolo]" e' stata ANNULLATA.
     *   Le iscrizioni raccolte erano insufficienti per confermare l'evento.
     */
    private String buildMessaggioAnnullamento(Proposal p) {
        return "L'iniziativa \"" + p.getTitle() + "\" e' stata ANNULLATA.\n"
             + "  Le iscrizioni raccolte erano insufficienti per confermare l'evento.\n"
             + "  Iscritti: " + p.getRegistrationCount()
             + " / " + p.getParticipantsStr() + " richiesti.";
    }

    // ================================================================
    // CONSEGNA
    // ================================================================

    /**
     * Consegna una notifica a tutti i fruitori il cui username è nella
     * lista registrations della proposta.
     *
     * I fruitori vengono cercati per username in ApplicationState.getFruitori().
     * Se uno username non corrisponde a nessun Fruitore registrato (caso
     * anomalo che non dovrebbe accadere), viene silenziosamente ignorato
     * per non bloccare la consegna agli altri.
     *
     * @param proposal la proposta coinvolta
     * @param type     tipo semantico della notifica
     * @param message  testo del messaggio
     */
    private void consegnaATuttiGliIscritti(Proposal proposal,
                                           Notification.Type type,
                                           String message) {

        List<String> usernames = proposal.getRegistrations();

        for (String username : usernames) {
            Fruitore fruitore = trovaFruitore(username);
            if (fruitore == null) {
                // Username non trovato: caso anomalo, non blocca gli altri
                System.err.println("[NotificaService] Fruitore non trovato: " + username);
                continue;
            }
            // Ogni fruitore riceve una propria istanza della notifica
            // (stesso tipo e testo, ma id e timestamp indipendenti)
            Notification notifica = new Notification(type, message);
            fruitore.addNotification(notifica);
        }
    }

    /**
     * Cerca un Fruitore per username in ApplicationState.
     *
     * @param username username da cercare
     * @return il Fruitore corrispondente, o null se non trovato
     */
    private Fruitore trovaFruitore(String username) {
        return state.getFruitori().stream()
                .filter(f -> f.getUsername().equals(username))
                .findFirst()
                .orElse(null);
    }

    // ================================================================
    // UTILITY
    // ================================================================

    /**
     * Formatta una stringa data già in formato dd/MM/yyyy.
     * Se la stringa è già nel formato corretto la restituisce invariata;
     * in caso contrario la restituisce così com'è (fallback sicuro).
     */
    private String formatData(String raw) {
        if (raw == null || raw.isBlank()) return "(data non specificata)";
        return raw.trim();
    }
}