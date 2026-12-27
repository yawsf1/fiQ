package ma.fiq.common;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Pattern;
import org.junit.jupiter.api.Test;

/** The services are layered: controller or listener, then service, then repository; the model is shared. See docs/architecture.md. */
class LayersTest {
    private static final List<String> SERVICES = List.of("gateway", "identity", "account", "submission", "intelligence", "trust", "protection");
    /** Classes that belong to a whole service and not to one of its layers. */
    private static final List<String> ROOT = List.of("SessionUser.java");

    private interface Rule {
        boolean broken(String layer, String code);
    }

    private static List<String> offenders(Rule rule) throws IOException {
        List<String> found = new ArrayList<>();
        int read = 0;
        for (String service : SERVICES) {
            Path root = Path.of("..", service, "src/main/java/ma/fiq", service);
            try (var files = Files.walk(root)) {
                for (Path file : files.filter(f -> f.toString().endsWith(".java")).toList()) {
                    read++;
                    Path inside = root.relativize(file);
                    if (rule.broken(inside.getNameCount() == 1 ? "" : inside.getName(0).toString(), Files.readString(file))) found.add(service + "/" + inside);
                }
            }
        }
        assertThat(read).as("files read").isGreaterThan(80);
        return found;
    }

    private static boolean uses(String code, String layer) {
        return code.matches("(?s).*\\bimport ma\\.fiq\\.\\w+\\." + layer + "\\..*");
    }

    @Test
    void onlyRepositoriesTalkToTheDatabase() throws IOException {
        assertThat(offenders((layer, code) -> !layer.equals("repository") && code.matches("(?s).*\\b(JdbcClient|JdbcTemplate|EntityManager)\\b.*"))).isEmpty();
    }

    @Test
    void controllersAndListenersGoThroughAService() throws IOException {
        assertThat(offenders((layer, code) -> List.of("controller", "listener").contains(layer) && uses(code, "repository"))).isEmpty();
    }

    @Test
    void nothingDependsOnTheLayerAboveIt() throws IOException {
        assertThat(offenders((layer, code) -> layer.equals("service") && (uses(code, "controller") || uses(code, "listener")))).isEmpty();
        assertThat(offenders((layer, code) -> layer.equals("repository") && (uses(code, "controller") || uses(code, "listener") || uses(code, "service")))).isEmpty();
        assertThat(offenders((layer, code) -> layer.equals("model") && (uses(code, "controller") || uses(code, "service") || uses(code, "repository")))).isEmpty();
    }

    @Test
    void everyClassHasItsPlace() throws IOException {
        var layers = List.of("controller", "service", "repository", "model", "listener", "config", "security");
        assertThat(offenders((layer, code) -> !layers.contains(layer) && !code.contains("@SpringBootApplication"))).allMatch(f -> ROOT.stream().anyMatch(f::endsWith));
    }

    /** Two beans of one name stop a service from starting, and the ones of the demonstration only exist outside the tests. */
    @Test
    void noBeanSharesItsNameWithAClass() throws IOException {
        for (String service : SERVICES) {
            List<String> classes = new ArrayList<>();
            List<String> beans = new ArrayList<>();
            try (var files = Files.walk(Path.of("..", service, "src/main/java"))) {
                for (Path file : files.filter(f -> f.toString().endsWith(".java")).toList()) {
                    String name = file.getFileName().toString().replace(".java", "");
                    String code = Files.readString(file);
                    if (code.matches("(?s).*\\n@(Component|Service|Repository|RestController|Configuration)\\b.*")) classes.add(Character.toLowerCase(name.charAt(0)) + name.substring(1));
                    Pattern.compile("@Bean\\b(?:\\s+@[^\\n]*)*\\s+(?:static )?[\\w<>?, .]+ (\\w+)\\(").matcher(code).results().forEach(m -> beans.add(m.group(1)));
                }
            }
            assertThat(beans).as("beans of " + service).isNotEmpty().doesNotContainAnyElementsOf(classes);
        }
    }
}
