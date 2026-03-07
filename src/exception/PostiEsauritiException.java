package exception;

/**
 * Lanciata da IscrizioneService quando il numero di iscritti ha già
 * raggiunto il valore del campo "Numero di partecipanti".
 *
 * Specifica: "L'applicazione rifiuterà l'iscrizione a una proposta da parte
 * del fruitore nel caso in cui tale proposta abbia già raccolto il numero
 * di partecipanti previsto."
 */
public class PostiEsauritiException extends IscrizioneException {

    public PostiEsauritiException(String proposalTitle, int maxParticipants) {
        super("Posti esauriti per la proposta '" + proposalTitle
            + "' (massimo " + maxParticipants + " partecipanti).");
    }
}