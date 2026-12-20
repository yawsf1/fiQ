package ma.fiq.common.error;

import java.util.List;
import java.util.Map;

/** The one error envelope returned by every service. See docs/api.md. */
public record ApiError(boolean success, Body error) {
    public record Body(String code, String messageKey, String message, int status, String traceId,
                       Map<String, Object> params, List<FieldError> fieldErrors) {}

    public record FieldError(String field, String code, String messageKey, Map<String, Object> params) {}
}
