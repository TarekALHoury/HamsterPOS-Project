# Hamster Restaurant POS

A CSC320 JavaFX course project with SQLite persistence. The UI and all controls are created programmatically; CSS provides the visual theme.

## Run

Requirements: JDK 25+ and Maven.

```bash
mvn clean javafx:run
```

The database is created at `data/restaurant-pos.db` on first launch.

## Demo login

- User: **Demo Cashier** (Admin role)
- PIN: **1234**

The PIN is never stored as plain text. It is salted and hashed with PBKDF2-HMAC-SHA256. All names and sales data are fictitious.

## Reset sample data

Close the program and delete `data/restaurant-pos.db`, then launch again.

## Finding your way around the code

See [CODE_GUIDE.md](CODE_GUIDE.md).
