package service;

import exception.AuthenticationException;
import exception.DuplicateUsernameException;
import model.ApplicationState;
import model.Configurator;
import model.Fruitore;

/**
 * FruitoreService — tutta la business logic di registrazione e
 * autenticazione dei fruitori (V3).
 *
 * Responsabilità:
 *   UC-14: primo accesso fruitore — crea un Fruitore pendente
 *   UC-14: completamento registrazione con credenziali personali
 *   UC-15: autenticazione fruitore nelle sessioni successive
 *
 * REGOLA UNICITÀ USERNAME (specifica V3):
 *   "Lo username di ciascun fruitore individua univocamente il fruitore stesso
 *   (esso non deve coincidere con lo username di alcun altro fruitore né di
 *   alcun configuratore)."
 *
 *   isUsernameTaken() controlla ENTRAMBE le liste (fruitori + configuratori)
 *   per garantire questa unicità globale.
 *
 * PATTERN PRIMO ACCESSO (identico ai configuratori):
 *   Le credenziali predefinite (admin/admin123) aprono sempre una nuova
 *   registrazione. Un fruitore già registrato usa le proprie credenziali.
 *
 * Invariante: state != null
 */
public class FruitoreService {

    private final ApplicationState state;

    /** @pre state != null */
    public FruitoreService(ApplicationState state) {
        assert state != null : "FruitoreService requires a non-null ApplicationState";
        this.state = state;
    }

    // ----------------------------------------------------------------
    // Queries
    // ----------------------------------------------------------------

    /**
     * Controlla se le credenziali inserite sono quelle predefinite di sistema.
     *
     * @pre username != null && password != null
     */
    public boolean isDefaultCredentials(String username, String password) {
        assert username != null && password != null;
        return ApplicationState.DEFAULT_USERNAME.equals(username)
            && ApplicationState.DEFAULT_PASSWORD.equals(password);
    }

    /**
     * Controlla se uno username è già occupato da qualsiasi utente del sistema:
     * fruitori esistenti + configuratori.
     *
     * Questo implementa la regola di unicità globale della specifica V3.
     *
     * @param username username da verificare (non null)
     * @return true se lo username è già in uso
     * @pre username != null
     */
    public boolean isUsernameTaken(String username) {
        assert username != null;
        String lower = username.toLowerCase().trim();

        boolean takenByFruitore = state.getFruitori().stream()
                .anyMatch(f -> f.getUsername().equalsIgnoreCase(lower));

        boolean takenByConfiguratore = state.getConfigurators().stream()
                .anyMatch(c -> c.getUsername().equalsIgnoreCase(lower));

        return takenByFruitore || takenByConfiguratore;
    }

    // ----------------------------------------------------------------
    // Commands — UC-14
    // ----------------------------------------------------------------

    /**
     * Crea un nuovo Fruitore pendente che dovrà completare la registrazione.
     *
     * Lo username temporaneo è univoco per costruzione (usa il timestamp)
     * e verrà sostituito da quello scelto dal fruitore durante la registrazione.
     *
     * @return il nuovo Fruitore con firstLogin=true, già aggiunto all'ApplicationState
     * @post il fruitore è in ApplicationState.getFruitori()
     * @post fruitore.isFirstLogin() == true
     */
    public Fruitore createPendingFruitore() {
        String tempUsername = ApplicationState.DEFAULT_USERNAME
                + "_fruitore_pending_" + System.currentTimeMillis();

        Fruitore f = new Fruitore(tempUsername, ApplicationState.DEFAULT_PASSWORD);
        state.addFruitore(f);

        assert state.getFruitori().contains(f);
        assert f.isFirstLogin();
        return f;
    }

    /**
     * Completa la registrazione assegnando credenziali personali al fruitore.
     *
     * Verifica l'unicità globale dello username (fruitori + configuratori),
     * escludendo il fruitore pendente corrente dal controllo.
     *
     * @param fruitore    il fruitore pendente da registrare
     * @param newUsername username scelto dal fruitore
     * @param newPassword password scelta dal fruitore
     * @throws DuplicateUsernameException se newUsername è già usato da qualsiasi utente
     * @pre fruitore != null && fruitore.isFirstLogin()
     * @pre newUsername != null && !newUsername.isBlank()
     * @pre newPassword != null && !newPassword.isBlank()
     * @post !fruitore.isFirstLogin()
     * @post fruitore.getUsername().equals(newUsername.trim())
     */
    public void completeRegistration(Fruitore fruitore,
                                     String newUsername,
                                     String newPassword)
            throws DuplicateUsernameException {

        assert fruitore   != null && fruitore.isFirstLogin() : "Fruitore must be in firstLogin state";
        assert newUsername != null && !newUsername.isBlank() : "New username must not be blank";
        assert newPassword != null && !newPassword.isBlank() : "New password must not be blank";

        String trimmed = newUsername.trim();

        // Controlla unicità globale — esclude il fruitore pendente corrente
        boolean takenByOtherFruitore = state.getFruitori().stream()
                .filter(f -> f != fruitore)
                .anyMatch(f -> f.getUsername().equalsIgnoreCase(trimmed));

        boolean takenByConfiguratore = state.getConfigurators().stream()
                .anyMatch(c -> c.getUsername().equalsIgnoreCase(trimmed));

        if (takenByOtherFruitore || takenByConfiguratore) {
            throw new DuplicateUsernameException(trimmed);
        }

        fruitore.setPersonalCredentials(trimmed, newPassword);

        assert !fruitore.isFirstLogin()                         : "Post-condition: firstLogin must be false";
        assert fruitore.getUsername().equals(trimmed)           : "Post-condition: username mismatch";
    }

    // ----------------------------------------------------------------
    // Commands — UC-15
    // ----------------------------------------------------------------

    /**
     * Autentica un fruitore con username e password personali.
     *
     * @param username username del fruitore
     * @param password password del fruitore
     * @return il Fruitore autenticato
     * @throws AuthenticationException se nessun fruitore corrisponde
     * @pre username != null && password != null
     */
    public Fruitore authenticate(String username, String password)
            throws AuthenticationException {

        assert username != null && password != null;

        return state.getFruitori().stream()
                .filter(f -> !f.isFirstLogin()) // esclude pendenti non ancora registrati
                .filter(f -> f.authenticate(username, password))
                .findFirst()
                .orElseThrow(AuthenticationException::new);
    }
}