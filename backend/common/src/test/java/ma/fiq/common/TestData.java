package ma.fiq.common;

import java.util.List;
import java.util.UUID;
import ma.fiq.common.security.Actor;
import ma.fiq.common.security.InternalTokens;

/** Shared by the integration tests of every service. */
public final class TestData {
    private TestData() {}

    public static Actor person() {
        UUID id = UUID.randomUUID();
        return new Actor(id, id.toString().substring(0, 8) + "@example.test", "Person " + id.toString().substring(0, 4), List.of("USER"));
    }

    public static Actor with(Actor a, String... roles) {
        return new Actor(a.id(), a.email(), a.name(), List.of(roles));
    }

    public static String bearer(InternalTokens tokens, Actor a) {
        return "Bearer " + tokens.forUser(a.id(), a.email(), a.name(), a.roles());
    }
}
