package ma.fiq.common.events;

import java.nio.charset.StandardCharsets;
import java.util.function.Consumer;
import ma.fiq.common.web.Correlation;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.slf4j.MDC;
import org.springframework.amqp.core.Message;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.transaction.support.TransactionTemplate;
import tools.jackson.databind.json.JsonMapper;

/** Idempotent consumption: the processed marker and the handler's writes share one transaction. */
public class Inbox {
    private static final Logger log = LoggerFactory.getLogger(Inbox.class);
    private final JdbcClient jdbc;
    private final TransactionTemplate tx;
    private final JsonMapper json;

    public Inbox(JdbcClient jdbc, TransactionTemplate tx, JsonMapper json) {
        this.jdbc = jdbc;
        this.tx = tx;
        this.json = json;
    }

    public Event read(Message message) {
        return json.readValue(new String(message.getBody(), StandardCharsets.UTF_8), Event.class);
    }

    public <T> void handle(Message message, String consumer, Class<T> type, Consumer<T> handler) {
        Event event = read(message);
        if (event.correlationId() != null) MDC.put(Correlation.MDC_KEY, event.correlationId());
        try {
            tx.executeWithoutResult(s -> {
                int fresh = jdbc.sql("insert into processed_event(consumer, event_id) values (?, ?) on conflict do nothing").params(consumer, event.id()).update();
                if (fresh == 0) {
                    log.info("Skipping already processed {} {}", event.type(), event.id());
                    return;
                }
                handler.accept(json.treeToValue(event.payload(), type));
            });
        } finally {
            MDC.remove(Correlation.MDC_KEY);
        }
    }
}
