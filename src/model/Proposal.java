package model;

import java.io.Serializable;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Rappresenta una proposta di iniziativa ricreativa.
 *
 * Ciclo di vita V3:
 *   [bozza in memoria] → VALIDA → APERTA → CONFERMATA → CONCLUSA
 *                                        → ANNULLATA
 *
 * I valori dei campi sono memorizzati in una Map<String, String>
 * dove la chiave è il nome del campo e il valore è sempre una stringa.
 * La conversione al tipo corretto avviene nel ProposalService / StatoPropostaService.
 *
 * AGGIUNTE V3 rispetto a V2:
 *   - stateHistory: log immutabile dei passaggi di stato con data (UC-21)
 *   - registrations: lista username fruitori iscritti (UC-17)
 *   - transitionTo(): cambio stato controllato che aggiorna automaticamente stateHistory
 *   - addRegistration() / isRegistered(): gestione iscrizioni
 *
 * Invarianti:
 *   - id            != null
 *   - category      != null
 *   - state         != null
 *   - fieldValues   != null
 *   - registrations != null (nessun duplicato)
 *   - stateHistory  != null
 */
public class Proposal implements Serializable {

    private static final long serialVersionUID = 2L; // bumped for V3

    // ---- identificazione ----
    private final String   id;
    private final Category category;

    // ---- valori campi compilati (nome → valore stringa) ----
    private final Map<String, String> fieldValues;

    // ---- stato corrente e data di pubblicazione ----
    private ProposalState state;
    private LocalDate     publishDate;

    // ---- storico passaggi di stato (V3) ----
    // Lista crescente e mai decrescente: ogni entry è immutabile.
    // La specifica dice: "senza cancellare la registrazione relativa
    // a ciascuno degli stati precedenti della proposta stessa."
    private final List<StateChange> stateHistory;

    // ---- iscrizioni (V3) ----
    // Lista di username univoci (nessun duplicato garantito da addRegistration).
    // Può cambiare solo quando la proposta è APERTA.
    private final List<String> registrations;

    // ----------------------------------------------------------------
    // Costruttore
    // ----------------------------------------------------------------

    /**
     * Costruttore usato da ProposalService.createDraft().
     * Inizializza lo stato a VALIDA — non aggiunge ancora nessuna entry
     * allo stateHistory perché VALIDA è uno stato temporaneo in memoria.
     *
     * @pre category != null
     */
    public Proposal(Category category) {
        assert category != null : "Category must not be null";
        this.id           = UUID.randomUUID().toString();
        this.category     = category;
        this.fieldValues  = new LinkedHashMap<>();
        this.state        = ProposalState.VALIDA;
        this.publishDate  = null;
        this.stateHistory = new ArrayList<>();
        this.registrations = new ArrayList<>();
    }

    // ----------------------------------------------------------------
    // Queries
    // ----------------------------------------------------------------

    public String        getId()          { return id; }
    public Category      getCategory()    { return category; }
    public ProposalState getState()       { return state; }
    public LocalDate     getPublishDate() { return publishDate; }

    /** @return copia immutabile dei valori dei campi */
    public Map<String, String> getFieldValues() {
        return Collections.unmodifiableMap(fieldValues);
    }

    /**
     * Storico immutabile dei passaggi di stato.
     * Ogni entry è un (stato, data) e viene aggiunta da transitionTo().
     * La lista cresce monotonicamente nel tempo.
     *
     * @return lista immutabile, ordine cronologico di inserimento
     */
    public List<StateChange> getStateHistory() {
        return Collections.unmodifiableList(stateHistory);
    }

    /**
     * Lista degli username dei fruitori iscritti.
     * Immutabile dall'esterno: usare addRegistration().
     * Può contenere elementi solo quando la proposta è APERTA.
     *
     * @return lista immutabile senza duplicati
     */
    public List<String> getRegistrations() {
        return Collections.unmodifiableList(registrations);
    }

    /**
     * Numero di iscritti attuali.
     * Shortcut per getRegistrations().size().
     */
    public int getRegistrationCount() {
        return registrations.size();
    }

    /**
     * Controlla se un fruitore è già iscritto a questa proposta.
     *
     * @param username username del fruitore
     * @return true se lo username è nella lista registrations
     * @pre username != null
     */
    public boolean isRegistered(String username) {
        assert username != null : "Username must not be null";
        return registrations.contains(username.trim());
    }

    // ---- shortcut per i campi base più usati ----

    public String getTitle()           { return fieldValues.getOrDefault("Titolo", ""); }
    public String getEventDateStr()    { return fieldValues.getOrDefault("Data", ""); }
    public String getDeadlineStr()     { return fieldValues.getOrDefault("Termine ultimo di iscrizione", ""); }
    public String getPlace()           { return fieldValues.getOrDefault("Luogo", ""); }
    public String getQuota()           { return fieldValues.getOrDefault("Quota individuale", ""); }
    public String getTimeStr()         { return fieldValues.getOrDefault("Ora", ""); }
    public String getParticipantsStr() { return fieldValues.getOrDefault("Numero di partecipanti", ""); }

    // ----------------------------------------------------------------
    // Commands — usati da ProposalService e StatoPropostaService
    // ----------------------------------------------------------------

    /**
     * Imposta o sovrascrive il valore di un campo.
     *
     * @param name  nome del campo (non null)
     * @param value valore stringa (null viene normalizzato a "")
     * @pre name != null
     */
    public void setFieldValue(String name, String value) {
        assert name != null : "Field name must not be null";
        fieldValues.put(name, value == null ? "" : value);
    }

    /**
     * Cambia lo stato della proposta e aggiunge la entry allo stateHistory.
     *
     * Questo è l'UNICO metodo corretto per cambiare stato in V3.
     * Garantisce che ogni transizione venga registrata nello storico.
     *
     * Il vecchio setState() (usato in V2) è mantenuto solo per
     * compatibilità con ProposalService.publish() che deve impostare
     * APERTA insieme a publishDate in un'unica operazione logica;
     * in quel caso publish() chiama direttamente transitionTo().
     *
     * Transizioni consentite:
     *   VALIDA   → APERTA
     *   APERTA   → CONFERMATA | ANNULLATA
     *   CONFERMATA → CONCLUSA
     *
     * @param newState nuovo stato
     * @param date     data in cui la transizione avviene
     * @throws IllegalStateException se la transizione non è consentita
     * @pre newState != null && date != null
     * @pre !state.isTerminal()
     * @post state == newState
     * @post stateHistory contiene una entry (newState, date)
     */
    public void transitionTo(ProposalState newState, LocalDate date) {
        assert newState != null : "New state must not be null";
        assert date     != null : "Date must not be null";

        if (state.isTerminal()) {
            throw new IllegalStateException(
                "Impossibile cambiare stato: la proposta è già in stato terminale " + state);
        }
        if (!isTransitionAllowed(state, newState)) {
            throw new IllegalStateException(
                "Transizione non consentita: " + state + " → " + newState);
        }

        this.state = newState;
        stateHistory.add(new StateChange(newState, date));

        assert this.state == newState : "Post-condition: state not updated";
    }

    /**
     * Verifica se una transizione di stato è consentita.
     * Codifica il grafo delle transizioni valide.
     */
    private boolean isTransitionAllowed(ProposalState from, ProposalState to) {
        switch (from) {
            case VALIDA:      return to == ProposalState.APERTA;
            case APERTA:      return to == ProposalState.CONFERMATA
                                  || to == ProposalState.ANNULLATA;
            case CONFERMATA:  return to == ProposalState.CONCLUSA;
            default:          return false; // ANNULLATA, CONCLUSA, RITIRATA sono terminali
        }
    }

    /**
     * Aggiunge uno username alla lista degli iscritti.
     *
     * Precondizioni di business (verificate da IscrizioneService,
     * non ripetute qui per separare responsabilità):
     *   - la proposta è APERTA
     *   - il termine non è scaduto
     *   - i posti non sono esauriti
     *   - lo username non è già presente
     *
     * @param username username del fruitore da aggiungere
     * @pre username != null && !username.isBlank()
     * @pre !isRegistered(username)
     * @post isRegistered(username)
     */
    public void addRegistration(String username) {
        assert username != null && !username.isBlank() : "Username must not be null or blank";
        assert !isRegistered(username)                 : "Username already registered: " + username;

        registrations.add(username.trim());

        assert isRegistered(username) : "Post-condition: username not in registrations";
    }

    /**
     * Imposta la data di pubblicazione.
     * Chiamato da ProposalService.publish() insieme a transitionTo(APERTA).
     *
     * @param date data di pubblicazione
     * @pre date != null
     */
    public void setPublishDate(LocalDate date) {
        assert date != null : "Publish date must not be null";
        this.publishDate = date;
    }

    // ----------------------------------------------------------------
    // Invariante
    // ----------------------------------------------------------------

    public boolean repOk() {
        return id           != null && !id.isBlank()
            && category     != null
            && state        != null
            && fieldValues  != null
            && registrations != null
            && stateHistory  != null;
    }

    @Override
    public String toString() {
        return String.format("Proposal[%s | cat=%s | stato=%s | titolo=%s | iscritti=%d]",
            id.substring(0, 8), category.getName(), state, getTitle(), registrations.size());
    }
}