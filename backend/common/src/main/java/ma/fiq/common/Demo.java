package ma.fiq.common;

import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.UUID;

/** Deterministic identities of the synthetic demonstration dataset, shared by every service's seeder. */
public final class Demo {
    private Demo() {}

    public record User(String handle, String name, String role, String language, String region) {
        public UUID id() {
            return Demo.id("user:" + handle);
        }

        public String email() {
            return handle + "@demo.fiq.test";
        }
    }

    public static final User SALMA = new User("salma", "Salma Bennis", "USER", "fr", "CASABLANCA_SETTAT");
    public static final User KARIM = new User("karim", "Karim Bennis", "USER", "ar", "FES_MEKNES");
    public static final User FATIMA = new User("fatima", "Fatima Bennis", "USER", "ar", "FES_MEKNES");
    public static final User NADIA = new User("nadia", "Nadia El Fassi", "USER", "fr", "RABAT_SALE_KENITRA");
    public static final User YASSIR = new User("yassir", "Yassir Amrani", "USER", "en", "CASABLANCA_SETTAT");
    public static final User IMANE = new User("imane", "Imane Tazi", "MODERATOR", "fr", "RABAT_SALE_KENITRA");
    public static final User ADMIN = new User("admin", "Omar Idrissi", "ADMIN", "en", "RABAT_SALE_KENITRA");
    public static final List<User> USERS = List.of(SALMA, KARIM, FATIMA, NADIA, YASSIR, IMANE, ADMIN);

    public static final UUID FAMILY = id("family:bennis");
    public static final UUID ORG_BANK = id("org:atlas");
    public static final UUID ORG_SHOP = id("org:souk");
    /** Three more invented banks, so the demonstration can show what one bank alone cannot see. */
    public static final Map<UUID, String> PARTNERS = new TreeMap<>(Map.of(id("org:rif"), "Banque Rif (démo)", id("org:toubkal"), "Banque Toubkal (démo)", id("org:dirham"), "Dirham Pay (démo)"));

    /** Synthetic account numbers: bank code 999 is not assigned in Morocco, the check digits are valid. */
    public static final String RIB_REPORTED = rib("9997800000000000000017");
    public static final String RIB_CLEAN = rib("9997800000000000000099");

    /** Completes 22 digits with a valid key. */
    public static String rib(String first22) {
        var m = java.math.BigInteger.valueOf(97);
        return first22 + String.format("%02d", 97 - new java.math.BigInteger(first22 + "00").mod(m).intValue());
    }

    public static UUID id(String name) {
        return UUID.nameUUIDFromBytes(("fiq-demo:" + name).getBytes(StandardCharsets.UTF_8));
    }
}
