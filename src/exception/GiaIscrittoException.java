package exception;

/**
 * Lanciata da IscrizioneService quando un fruitore tenta di iscriversi
 * a una proposta alla quale è già iscritto.
 *
 * Specifica: "Un fruitore può avere (al più) un'unica iscrizione
 * a ciascuna proposta aperta."
 */
public class GiaIscrittoException extends IscrizioneException {

    public GiaIscrittoException(String username, String proposalTitle) {
        super("Il fruitore '" + username + "' e' gia' iscritto alla proposta '"
            + proposalTitle + "'.");
    }
}