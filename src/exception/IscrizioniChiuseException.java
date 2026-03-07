package exception;

/**
 * Lanciata da IscrizioneService quando un fruitore tenta di iscriversi
 * a una proposta che non accetta più iscrizioni.
 *
 * Questo accade in due casi distinti:
 *   1. La proposta non è più nello stato APERTA
 *      (es. già CONFERMATA, ANNULLATA, CONCLUSA)
 *   2. La proposta è APERTA ma il "Termine ultimo di iscrizione" è scaduto
 *      (specifica: "solo fino alle ore 23.59 del giorno indicato")
 *
 * Il motivo viene incluso nel messaggio per aiutare la UI a mostrare
 * un messaggio significativo al fruitore.
 */
public class IscrizioniChiuseException extends IscrizioneException {

    public IscrizioniChiuseException(String proposalTitle, String reason) {
        super("Impossibile iscriversi alla proposta '" + proposalTitle
            + "': " + reason);
    }
}