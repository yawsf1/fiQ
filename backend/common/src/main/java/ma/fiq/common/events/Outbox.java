package ma.fiq.common.events;

import java.util.UUID;
import java.util.concurrent.TimeUnit;
import ma.fiq.common.web.Correlation;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.amqp.core.Message;
import org.springframework.amqp.core.MessageBuilder;
import org.springframework.amqp.core.MessageDeliveryMode;
import org.springframework.amqp.rabbit.connection.CorrelationData;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.json.JsonMapper;

/** Transactional outbox: events commit with the state change and are relayed after broker confirmation. */
public class Outbox {
    private static final Logger log = LoggerFactory.getLogger(Outbox.class);
    private final JdbcClient jdbc;
    private final RabbitTemplate rabbit;
    private final JsonMapper json;
    private final String producer;

    public Outbox(JdbcClient jdbc, RabbitTemplate rabbit, JsonMapper json, String producer) {
        this.jdbc = jdbc;
        this.rabbit = rabbit;
        this.json = json;
        this.producer = producer;
    }

    @Transactional(propagation = Propagation.MANDATORY)
    public void publish(String type, Object payload) {
        jdbc.sql("insert into outbox(id, type, payload, correlation_id) values (?, ?, ?::jsonb, ?)")
            .params(UUID.randomUUID(), type, json.writeValueAsString(payload), Correlation.current()).update();
    }

    private record Row(UUID id, String type, String payload, String correlationId, java.time.OffsetDateTime createdAt) {}

    @Scheduled(fixedDelayString = "${fiq.outbox.delay:400}")
    @Transactional
    public void relay() {
        var rows = jdbc.sql("select id, type, payload::text as payload, correlation_id, created_at from outbox where published_at is null order by seq limit 50 for update skip locked")
            .query(Row.class).list();
        for (Row row : rows) {
            var envelope = new Event(row.id, row.type, row.createdAt.toInstant(), producer, row.correlationId, json.readTree(row.payload));
            Message message = MessageBuilder.withBody(json.writeValueAsBytes(envelope)).setContentType("application/json")
                .setMessageId(row.id.toString()).setDeliveryMode(MessageDeliveryMode.PERSISTENT).build();
            try {
                var confirm = new CorrelationData(row.id.toString());
                rabbit.send(Messaging.EXCHANGE, row.type, message, confirm);
                if (!confirm.getFuture().get(5, TimeUnit.SECONDS).ack()) throw new IllegalStateException("nack");
            } catch (Exception e) {
                if (e instanceof InterruptedException) Thread.currentThread().interrupt();
                log.warn("Broker did not confirm {}; will retry ({})", row.type, e.getClass().getSimpleName());
                return; // keep order: rows already confirmed commit, the rest stay pending
            }
            jdbc.sql("update outbox set published_at = now() where id = ?").param(row.id).update();
        }
    }

    @Scheduled(fixedDelay = 3_600_000, initialDelay = 600_000)
    @Transactional
    public void purge() {
        jdbc.sql("delete from outbox where published_at < now() - interval '3 days'").update();
        jdbc.sql("delete from processed_event where processed_at < now() - interval '14 days'").update();
    }
}
