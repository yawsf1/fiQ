package ma.fiq.common.events;

import java.time.Instant;
import java.util.UUID;
import tools.jackson.databind.JsonNode;

/** Wire envelope. {@code type} carries the major version, e.g. {@code submission.analyzed.v1}. */
public record Event(UUID id, String type, Instant occurredAt, String producer, String correlationId, JsonNode payload) {}
