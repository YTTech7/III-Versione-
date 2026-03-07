package model;

import java.io.Serializable;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * Rappresenta un fruitore: utente front-end dell'applicazione (V3).
 *
 * Un fruitore può:
 *   - visualizzare la bacheca
 *   - iscriversi a proposte aperte
 *   - leggere e cancellare notifiche nel proprio spazio personale
 *
 * Lo username di un fruitore deve essere univoco rispetto a TUTTI
 * gli utenti del sistema (fruitori + configuratori).
 * Questo invariante è verificato da AuthService/FruitoreService,
 * non da questa classe.
 *
 * Invarianti:
 *   - username != null && !username.isBlank()
 *   - password != null && !password.isBlank()
 *   - notifications != null
 */
public class Fruitore implements Serializable {

    private static final long serialVersionUID = 1L;

    private String       username;
    private String       password;
    private boolean      firstLogin;

    /**
     * Spazio personale: lista di notifiche ricevute.
     * Il fruitore può cancellarle selettivamente (UC-19).
     * L'ordine è cronologico di ricezione (più vecchia prima).
     * La UI le mostrerà in ordine inverso.
     */
    private final List<Notification> notifications;

    // ----------------------------------------------------------------
    // Costruttore
    // ----------------------------------------------------------------

    /**
     * Crea un nuovo fruitore in attesa di completare la registrazione.
     * Usato da FruitoreService.createPendingFruitore().
     *
     * @param username username temporaneo (sarà sostituito al primo login)
     * @param password password temporanea (sarà sostituita al primo login)
     * @pre username != null && !username.isBlank()
     * @pre password != null && !password.isBlank()
     */
    public Fruitore(String username, String password) {
        assert username != null && !username.isBlank() : "Username must be non-null and non-blank";
        assert password != null && !password.isBlank() : "Password must be non-null and non-blank";
        this.username      = username.trim();
        this.password      = password;
        this.firstLogin    = true;
        this.notifications = new ArrayList<>();
    }

    // ----------------------------------------------------------------
    // Queries
    // ----------------------------------------------------------------

    /** @return lo username univoco del fruitore */
    public String getUsername() { return username; }

    /** @return true se il fruitore non ha ancora completato la registrazione */
    public boolean isFirstLogin() { return firstLogin; }

    /**
     * Verifica le credenziali.
     *
     * @param username username da verificare
     * @param password password da verificare
     * @return true se entrambi corrispondono
     * @pre username != null && password != null
     */
    public boolean authenticate(String username, String password) {
        assert username != null && password != null : "Credentials must not be null";
        return this.username.equals(username.trim()) && this.password.equals(password);
    }

    /**
     * Vista immutabile delle notifiche nello spazio personale.
     * Per modificare la lista usare addNotification() / removeNotification().
     *
     * @return lista immutabile, ordine cronologico di ricezione
     */
    public List<Notification> getNotifications() {
        return Collections.unmodifiableList(notifications);
    }

    // ----------------------------------------------------------------
    // Commands
    // ----------------------------------------------------------------

    /**
     * Imposta le credenziali personali al termine del primo login.
     * Marca firstLogin = false.
     *
     * @param newUsername nuovo username scelto dal fruitore
     * @param newPassword nuova password scelta dal fruitore
     * @pre newUsername != null && !newUsername.isBlank()
     * @pre newPassword != null && !newPassword.isBlank()
     * @post !isFirstLogin()
     * @post getUsername().equals(newUsername.trim())
     */
    public void setPersonalCredentials(String newUsername, String newPassword) {
        assert newUsername != null && !newUsername.isBlank() : "New username must be non-null and non-blank";
        assert newPassword != null && !newPassword.isBlank() : "New password must be non-null and non-blank";
        this.username   = newUsername.trim();
        this.password   = newPassword;
        this.firstLogin = false;

        assert !isFirstLogin()                   : "Post-condition: firstLogin must be false";
        assert getUsername().equals(newUsername.trim()) : "Post-condition: username mismatch";
    }

    /**
     * Aggiunge una notifica allo spazio personale.
     * Chiamato da NotificaService quando una proposta cambia stato.
     *
     * @param n notifica da aggiungere
     * @pre n != null
     * @post getNotifications().contains(n)
     */
    public void addNotification(Notification n) {
        assert n != null : "Notification must not be null";
        notifications.add(n);
        assert getNotifications().contains(n) : "Post-condition: notification not added";
    }

    /**
     * Rimuove una notifica dallo spazio personale (UC-19).
     * Se la notifica non è presente non fa nulla (operazione idempotente).
     *
     * @param n notifica da rimuovere
     * @pre n != null
     */
    public void removeNotification(Notification n) {
        assert n != null : "Notification must not be null";
        notifications.remove(n);
    }

    // ----------------------------------------------------------------
    // Invariante
    // ----------------------------------------------------------------

    public boolean repOk() {
        return username != null && !username.isBlank()
            && password != null && !password.isBlank()
            && notifications != null;
    }

    @Override
    public String toString() {
        return "Fruitore[" + username + "]";
    }
}