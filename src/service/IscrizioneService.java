package service;

import exception.GiaIscrittoException;
import exception.IscrizioniChiuseException;
import exception.PostiEsauritiException;
import model.ApplicationState;
import model.Fruitore;
import model.Proposal;
import model.ProposalState;

import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.util.List;
import java.util.stream.Collectors;

/**
 * IscrizioneService — tutta la business logic delle iscrizioni dei fruitori
 * alle proposte di iniziativa (V3).
 *
 * Responsabilità:
 *   UC-17: verificare le condizioni di iscrizione e registrare l'adesione
 *   UC-16: calcolare i posti disponibili per la visualizzazione in bacheca
 *
 * REGOLE DI ISCRIZIONE (specifica V3):
 *
 *   Regola 1 — Stato proposta:
 *     L'iscrizione è possibile solo a proposte in stato APERTA.
 *
 *   Regola 2 — Termine di iscrizione:
 *     "L'iscrizione è possibile solo fino alle ore 23.59 del giorno indicato
 *     dal campo 'Termine ultimo di iscrizione'."
 *     Implementazione: deadline >= LocalDate.now()
 *     (il giorno stesso è ancora valido; il giorno successivo no)
 *
 *   Regola 3 — Unicità iscrizione:
 *     "Un fruitore può avere (al più) un'unica iscrizione a ciascuna proposta."
 *
 *   Regola 4 — Posti disponibili:
 *     "L'applicazione rifiuterà l'iscrizione nel caso in cui la proposta
 *     abbia già raccolto il numero di partecipanti previsto."
 *     Condizione: iscritti correnti < Numero di partecipanti
 *
 *   Regola 5 — Solo se stesso:
 *     "Un fruitore può iscrivere solo se stesso alla proposta."
 *     Questa regola è garantita dall'architettura: il controller passa sempre
 *     il currentFruitore come parametro, non un username scelto dall'utente.
 *
 * Invariante: state != null
 */
public class IscrizioneService {

    private static final DateTimeFormatter DATE_FMT =
            DateTimeFormatter.ofPattern("dd/MM/yyyy");

    private final ApplicationState state;

    /** @pre state != null */
    public IscrizioneService(ApplicationState state) {
        assert state != null : "IscrizioneService requires a non-null ApplicationState";
        this.state = state;
    }

    // ================================================================
    // UC-17: ISCRIZIONE A PROPOSTA
    // ================================================================

    /**
     * Verifica tutte le condizioni di iscrizione e aggiunge il fruitore
     * alla lista degli iscritti della proposta.
     *
     * Le regole vengono verificate nell'ordine che produce il messaggio
     * di errore più informativo per il fruitore:
     *   1. Stato proposta (APERTA?)
     *   2. Termine non scaduto
     *   3. Fruitore non già iscritto
     *   4. Posti disponibili
     *
     * @param fruitore il fruitore che vuole iscriversi (mai null)
     * @param proposal la proposta a cui iscriversi (mai null)
     * @throws IscrizioniChiuseException se la proposta non è APERTA o il termine è scaduto
     * @throws GiaIscrittoException      se il fruitore è già iscritto
     * @throws PostiEsauritiException    se i posti sono esauriti
     * @pre fruitore != null && !fruitore.isFirstLogin()
     * @pre proposal != null
     * @post proposal.isRegistered(fruitore.getUsername())
     */
    public void iscriviAdProposta(Fruitore fruitore, Proposal proposal)
            throws IscrizioniChiuseException,
                   GiaIscrittoException,
                   PostiEsauritiException {

        assert fruitore != null && !fruitore.isFirstLogin() : "Fruitore must be fully registered";
        assert proposal  != null                            : "Proposal must not be null";

        // ── Regola 1: la proposta deve essere APERTA ─────────────────
        if (proposal.getState() != ProposalState.APERTA) {
            throw new IscrizioniChiuseException(
                proposal.getTitle(),
                "la proposta e' in stato " + proposal.getState()
                + " e non accetta piu' iscrizioni.");
        }

        // ── Regola 2: termine di iscrizione non scaduto ──────────────
        LocalDate deadline = parseDeadline(proposal);
        if (LocalDate.now().isAfter(deadline)) {
            throw new IscrizioniChiuseException(
                proposal.getTitle(),
                "il termine di iscrizione (" + fmt(deadline) + ") e' scaduto.");
        }

        // ── Regola 3: fruitore non già iscritto ──────────────────────
        if (proposal.isRegistered(fruitore.getUsername())) {
            throw new GiaIscrittoException(fruitore.getUsername(), proposal.getTitle());
        }

        // ── Regola 4: posti disponibili ──────────────────────────────
        int maxParticipants = parseParticipants(proposal);
        if (proposal.getRegistrationCount() >= maxParticipants) {
            throw new PostiEsauritiException(proposal.getTitle(), maxParticipants);
        }

        // ── Tutte le regole passate: registra l'iscrizione ───────────
        proposal.addRegistration(fruitore.getUsername());

        assert proposal.isRegistered(fruitore.getUsername())
            : "Post-condition: fruitore non risulta iscritto dopo l'iscrizione";
    }

    // ================================================================
    // UC-16: POSTI DISPONIBILI (per la visualizzazione in bacheca)
    // ================================================================

    /**
     * Calcola i posti ancora disponibili per una proposta APERTA.
     *
     * @param proposal la proposta di cui calcolare i posti
     * @return numero di posti liberi (>= 0). Restituisce 0 se già piena.
     *         Restituisce Integer.MAX_VALUE se il campo partecipanti non è valido
     *         (non dovrebbe accadere grazie alla validazione in ProposalService).
     * @pre proposal != null
     */
    public int getPostiDisponibili(Proposal proposal) {
        assert proposal != null;
        try {
            int max = parseParticipants(proposal);
            return Math.max(0, max - proposal.getRegistrationCount());
        } catch (NumberFormatException e) {
            return Integer.MAX_VALUE; // campo non valido — non blocchiamo l'UI
        }
    }

    /**
     * Controlla se un fruitore è iscritto a una proposta specifica.
     *
     * @param fruitore il fruitore da verificare
     * @param proposal la proposta da verificare
     * @return true se il fruitore è già iscritto
     * @pre fruitore != null && proposal != null
     */
    public boolean isIscritto(Fruitore fruitore, Proposal proposal) {
        assert fruitore != null && proposal != null;
        return proposal.isRegistered(fruitore.getUsername());
    }

    /**
     * Restituisce tutte le proposte APERTE a cui un fruitore è iscritto.
     *
     * @param fruitore il fruitore di cui trovare le iscrizioni
     * @return lista di proposte (può essere vuota)
     * @pre fruitore != null
     */
    public List<Proposal> getIscrizioniAttive(Fruitore fruitore) {
        assert fruitore != null;
        return state.getProposals().stream()
                .filter(p -> p.getState() == ProposalState.APERTA)
                .filter(p -> p.isRegistered(fruitore.getUsername()))
                .collect(Collectors.toList());
    }

    // ================================================================
    // UTILITY PRIVATA
    // ================================================================

    /**
     * Parsa il termine di iscrizione dalla proposta.
     * Usa il formato dd/MM/yyyy standard del dominio.
     * In caso di errore di parsing restituisce LocalDate.MIN per
     * fallire silenziosamente (la proposta verrà rifiutata come scaduta).
     */
    private LocalDate parseDeadline(Proposal proposal) {
        String raw = proposal.getDeadlineStr();
        if (raw == null || raw.isBlank()) return LocalDate.MIN;
        try {
            return LocalDate.parse(raw.trim(), DATE_FMT);
        } catch (DateTimeParseException e) {
            return LocalDate.MIN; // data non parsabile → trattata come scaduta
        }
    }

    /**
     * Parsa il numero di partecipanti dalla proposta.
     *
     * @throws NumberFormatException se il valore non è un intero valido
     */
    private int parseParticipants(Proposal proposal) {
        String raw = proposal.getParticipantsStr();
        if (raw == null || raw.isBlank()) {
            throw new NumberFormatException("Campo 'Numero di partecipanti' mancante");
        }
        return Integer.parseInt(raw.trim());
    }

    private String fmt(LocalDate d) {
        return d.format(DATE_FMT);
    }
}