package ma.fiq.identity.model;



import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.Version;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import lombok.Getter;
import lombok.Setter;

@Entity
@Table(name = "users")
@Getter
@Setter
public class User {
    @Id
    private UUID id = UUID.randomUUID();
    private String email;
    private String name;
    private String passwordHash;
    private String role = "USER";
    private String status = "ACTIVE";
    private boolean emailVerified;
    private String language = "fr";
    private int failedAttempts;
    private Instant lockedUntil;
    private boolean demo;
    private Instant createdAt = Instant.now();
    @Version
    private Long version;

    public List<String> roles() {
        return switch (role) {
            case "ADMIN" -> List.of("USER", "MODERATOR", "ADMIN");
            case "MODERATOR" -> List.of("USER", "MODERATOR");
            default -> List.of("USER");
        };
    }
}
