package model;

import java.io.Serializable;
import java.time.LocalDate;

/**
 * Registrazione immutabile di un singolo passaggio di stato di una proposta (V3).
 *
 * Ogni volta che una Proposal cambia stato, viene creato un oggetto StateChange
 * che registra QUALE stato è stato assunto e QUANDO.
 * Questo oggetto viene aggiunto alla lista stateHistory di Proposal e
 * non viene mai rimosso: lo storico è cumulativo e immutabile.
 *
 * La specifica richiede esplicitamente di "salvare il nuovo stato della proposta
 * e la data in cui questo stato è stato assunto (senza cancellare la registrazione
 * relativa a ciascuno degli stati precedenti della proposta stessa)."
 *
 * Invarianti:
 *   - state    != null
 *   - date     != null
 */
public class StateChange implements Serializable {

    private static final long serialVersionUID = 1L;

    /** Stato assunto */
    private final ProposalState state;

    /**
     * Data in cui lo stato è stato assunto.
     * Usiamo LocalDate (non LocalDateTime) coerentemente con il resto
     * del dominio che ragiona in "giorni" (termine iscrizione, data evento, ecc.)
     */
    private final LocalDate date;

    // ----------------------------------------------------------------
    // Costruttore
    // ----------------------------------------------------------------

    /**
     * Crea una nuova registrazione di cambio stato.
     *
     * @param state stato assunto dalla proposta
     * @param date  data in cui lo stato è stato assunto
     * @pre state != null
     * @pre date  != null
     */
    public StateChange(ProposalState state, LocalDate date) {
        assert state != null : "State must not be null";
        assert date  != null : "Date must not be null";
        this.state = state;
        this.date  = date;
    }

    // ----------------------------------------------------------------
    // Queries (nessun setter — classe immutabile)
    // ----------------------------------------------------------------

    /** @return lo stato assunto */
    public ProposalState getState() { return state; }

    /** @return la data in cui lo stato è stato assunto */
    public LocalDate getDate() { return date; }

    // ----------------------------------------------------------------
    // Invariante
    // ----------------------------------------------------------------

    public boolean repOk() {
        return state != null && date != null;
    }

    @Override
    public String toString() {
        return String.format("StateChange[%s → %s]", state, date);
    }
}