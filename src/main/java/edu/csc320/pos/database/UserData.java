package edu.csc320.pos.database;

import static edu.csc320.pos.common.Models.*;

import java.security.SecureRandom;
import java.sql.*;
import java.util.*;

import javax.crypto.SecretKeyFactory;
import javax.crypto.spec.PBEKeySpec;

/** Users, PIN sign-in and what each role may open. */
public final class UserData {
    private final Database db;

    /** Works on the shared database connection. */
    public UserData(Database db) {
        this.db = db;
    }

    /**
     * Sign in: returns the active user whose PIN matches, or null. PINs are never stored as plain
     * text.
     */
    public User authenticate(String pin) {
        try (PreparedStatement p =
                db.connection()
                        .prepareStatement(
                                "SELECT id,name,role,pin_hash,salt FROM users WHERE active=1")) {
            try (ResultSet r = p.executeQuery()) {
                while (r.next())
                    if (hash(pin, Base64.getDecoder().decode(r.getString("salt")))
                            .equals(r.getString("pin_hash")))
                        return new User(r.getInt("id"), r.getString("name"), r.getString("role"));
            }
            return null;
        } catch (Exception e) {
            throw db.failure(e);
        }
    }

    /** Screens a cashier can be given. Sales is always available and Maintenance never is. */
    public static final List<String> CASHIER_AREAS =
            List.of("Order History", "Close Cash", "Stock", "Reports");

    /** The screens a Cashier is allowed to open. */
    public Set<String> cashierAccess() {
        String saved =
                db.scalar("SELECT COUNT(*) FROM settings WHERE key='cashier_access'") == 0
                        ? "Order History,Close Cash"
                        : db.settings().setting("cashier_access");
        return new HashSet<>(Arrays.asList(saved.split(",")));
    }

    /** Saves the ticks from Maintenance > Roles. */
    public void saveCashierAccess(List<String> areas) {
        db.settings().saveSetting("cashier_access", String.join(",", areas));
    }

    /** Permission check used by the side menu. Admins can open everything. */
    public boolean canOpen(User user, String area) {
        return user != null
                && ("Admin".equals(user.role())
                        || CASHIER_AREAS.contains(area) && cashierAccess().contains(area));
    }

    /** A PIN must be 4 to 8 digits and not already used by someone else. */
    private void checkPin(String pin, int ownerId) {
        if (!pin.matches("\\d{4,8}"))
            throw new IllegalArgumentException("PIN must contain 4 to 8 digits.");
        User owner = authenticate(pin);
        if (owner != null && owner.id() != ownerId)
            throw new IllegalArgumentException("Choose a different PIN.");
    }

    /** Changes name, role and, if typed, the PIN. There is always at least one Admin left. */
    public void updateUser(int id, String name, String role, String pin) {
        if (name == null || name.isBlank())
            throw new IllegalArgumentException("User name is required.");
        boolean newPin = pin != null && !pin.isEmpty();
        if (newPin) checkPin(pin, id);
        if (!"Admin".equals(role)
                && db.scalar(
                                "SELECT COUNT(*) FROM users WHERE active=1 AND role='Admin' AND"
                                        + " id<>"
                                        + id)
                        == 0) throw new IllegalArgumentException("Keep at least one Admin.");
        db.execute("UPDATE users SET name=?,role=? WHERE id=?", name.trim(), role, id);
        if (newPin)
            try {
                byte[] salt = new byte[16];
                new SecureRandom().nextBytes(salt);
                db.execute(
                        "UPDATE users SET pin_hash=?,salt=? WHERE id=?",
                        hash(pin, salt),
                        Base64.getEncoder().encodeToString(salt),
                        id);
            } catch (Exception e) {
                throw db.failure(e);
            }
    }

    /** Adds a user with a salted, hashed PIN. */
    public void createUser(String name, String role, String pin) {
        checkPin(pin, 0);
        try {
            byte[] salt = new byte[16];
            new SecureRandom().nextBytes(salt);
            try (PreparedStatement p =
                    db.connection()
                            .prepareStatement(
                                    "INSERT INTO users(name,role,pin_hash,salt) VALUES(?,?,?,?)")) {
                p.setString(1, name);
                p.setString(2, role);
                p.setString(3, hash(pin, salt));
                p.setString(4, Base64.getEncoder().encodeToString(salt));
                p.executeUpdate();
            }
        } catch (Exception e) {
            throw db.failure(e);
        }
    }

    /** Scrambles a PIN with its salt (PBKDF2) so it cannot be read back from the database. */
    private String hash(String pin, byte[] salt) throws Exception {
        PBEKeySpec spec = new PBEKeySpec(pin.toCharArray(), salt, 65_536, 256);
        return Base64.getEncoder()
                .encodeToString(
                        SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256")
                                .generateSecret(spec)
                                .getEncoded());
    }
}
