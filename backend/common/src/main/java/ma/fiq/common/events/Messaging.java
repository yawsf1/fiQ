package ma.fiq.common.events;

import java.util.ArrayList;
import java.util.List;
import org.springframework.amqp.core.Binding;
import org.springframework.amqp.core.BindingBuilder;
import org.springframework.amqp.core.Declarable;
import org.springframework.amqp.core.Declarables;
import org.springframework.amqp.core.DirectExchange;
import org.springframework.amqp.core.Queue;
import org.springframework.amqp.core.QueueBuilder;
import org.springframework.amqp.core.TopicExchange;

/** One topic exchange; each consumer owns a durable queue with its own dead-letter queue. */
public final class Messaging {
    public static final String EXCHANGE = "fiq.events";
    public static final String DLX = "fiq.dead-letters";

    private Messaging() {}

    public static Declarables queue(String name, String... eventTypes) {
        var exchange = new TopicExchange(EXCHANGE);
        var dlx = new DirectExchange(DLX);
        Queue queue = QueueBuilder.durable(name).deadLetterExchange(DLX).deadLetterRoutingKey(name).build();
        Queue dead = QueueBuilder.durable(name + ".dlq").build();
        List<Declarable> all = new ArrayList<>(List.of(exchange, dlx, queue, dead, BindingBuilder.bind(dead).to(dlx).with(name)));
        for (String type : eventTypes) {
            Binding binding = BindingBuilder.bind(queue).to(exchange).with(type);
            all.add(binding);
        }
        return new Declarables(all);
    }
}
