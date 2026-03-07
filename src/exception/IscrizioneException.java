package exception;

/**
 * Eccezione base per tutti gli errori di iscrizione a una proposta (V3).
 *
 * Le sottoclassi specializzano il motivo del rifiuto:
 *   - GiaIscrittoException    — fruitore già iscritto a questa proposta
 *   - PostiEsauritiException  — la proposta ha già raggiunto il numero di partecipanti
 *   - IscrizioniChiuseException — il termine di iscrizione è scaduto o la proposta
 *                                 non è più nello stato APERTA
 *
 * Tutte queste eccezioni sono checked (estendono DomainException) così
 * il compilatore forza il chiamante a gestirle.
 */
public class IscrizioneException extends DomainException {

    public IscrizioneException(String message) {
        super(message);
    }
}