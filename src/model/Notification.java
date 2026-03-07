package model;

import java.io.Serializable;
import java.time.LocalDateTime;
import java.util.UUID;

/**
 * Notifica inviata a un fruitore nello spazio personale (V3).
 *
 * Una notifica viene generata automaticamente da StatoPropostaService
 * quando una proposta cambia stato (APERTA → CONFERMATA o ANNULLATA).
 *
 * Il fruitore può leggerla e cancellarla selettivamente (UC-18, UC-19).
 * Una volta eliminata non è recuperabile.
 *
 * La persistenza è garantita dal fatto che Fruitore (che contiene la lista
 * di notifiche) è Serializable e viene salvato tramite PersistenceManager.
 *
 * Invarianti:
 *   - id != null
 *   - message != null && !message.isBlank()
 *   - receivedAt != null
 *   - type != null
 */
public class Notification implements Serializable {

    private static final long serialVersionUID = 1L;

    // ----------------------------------------------------------------
    // Tipi di notifica
    // ----------------------------------------------------------------

    /**
     * Tipo semantico della notifica.
     * Permette alla UI di formattare o filtrare per tipo senza
     * fare parsing del testo del messaggio.
     */
    public enum Type {
        /** La proposta ha raggiunto il numero di partecipanti: evento confermato */
        PROPOSTA_CONFERMATA,
        /** La proposta non ha raggiunto il numero di partecipanti: evento annullato */
        PROPOSTA_ANNULLATA
    }

    // ----------------------------------------------------------------
    // Campi
    // ----------------------------------------------------------------

    /** Identificatore univoco — utile per la selezione in UI */
    private final String        id;

    /** Tipo semantico — determina il contenuto atteso del messaggio */
    private final Type          type;

    /** Testo leggibile della notifica, generato da NotificaService */
    private final String        message;

    /** Data e ora in cui la notifica è stata generata e consegnata */
    private final LocalDateTime receivedAt;

    /**
     * Stato letta/non letta.
     * Opzionale (come da specifica): la UI può usarlo per evidenziare
     * le notifiche nuove ma non è obbligatorio mostrarlo.
     */
    private boolean read;

    // ----------------------------------------------------------------
    // Costruttore
    // ----------------------------------------------------------------

    /**
     * Crea una nuova notifica.
     * L'id viene generato automaticamente.
     * receivedAt viene impostato al momento della creazione.
     *
     * @param type    tipo semantico della notifica
     * @param message testo della notifica
     * @pre type != null
     * @pre message != null && !message.isBlank()
     */
    public Notification(Type type, String message) {
        assert type    != null                   : "Type must not be null";
        assert message != null && !message.isBlank() : "Message must not be null or blank";

        this.id         = UUID.randomUUID().toString();
        this.type       = type;
        this.message    = message;
        this.receivedAt = LocalDateTime.now();
        this.read       = false;
    }

    // ----------------------------------------------------------------
    // Queries
    // ----------------------------------------------------------------

    /** @return identificatore univoco della notifica */
    public String getId() { return id; }

    /** @return tipo semantico */
    public Type getType() { return type; }

    /** @return testo leggibile della notifica */
    public String getMessage() { return message; }

    /** @return data e ora di ricezione */
    public LocalDateTime getReceivedAt() { return receivedAt; }

    /** @return true se il fruitore ha già letto questa notifica */
    public boolean isRead() { return read; }

    // ----------------------------------------------------------------
    // Commands
    // ----------------------------------------------------------------

    /**
     * Marca la notifica come letta.
     * Operazione idempotente: chiamarla più volte non produce effetti.
     *
     * @post isRead()
     */
    public void markAsRead() {
        this.read = true;
        assert isRead() : "Post-condition: notification must be marked as read";
    }

    // ----------------------------------------------------------------
    // Invariante
    // ----------------------------------------------------------------

    public boolean repOk() {
        return id        != null && !id.isBlank()
            && message   != null && !message.isBlank()
            && receivedAt != null
            && type       != null;
    }

    @Override
    public String toString() {
        return String.format("Notification[%s | %s | %s | letta=%b]",
            id.substring(0, 8), type, receivedAt.toLocalDate(), read);
    }
}