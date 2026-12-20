package ma.fiq.common.error;

import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import ma.fiq.common.web.Correlation;
import org.springframework.context.MessageSource;
import org.springframework.context.i18n.LocaleContextHolder;
import org.springframework.http.MediaType;
import tools.jackson.databind.json.JsonMapper;

/** Builds localized error bodies; also writes them directly from servlet filters. */
public class ErrorWriter {
    private final MessageSource messages;
    private final JsonMapper json;

    public ErrorWriter(MessageSource messages, JsonMapper json) {
        this.messages = messages;
        this.json = json;
    }

    public ApiError build(ErrorCode code, Map<String, Object> params, List<ApiError.FieldError> fields) {
        Locale locale = LocaleContextHolder.getLocale();
        String message = messages.getMessage(code.key, null, code.name(), locale);
        return new ApiError(false, new ApiError.Body(code.name(), code.key, message, code.status, Correlation.current(), params, fields));
    }

    public void write(HttpServletResponse response, ErrorCode code) throws IOException {
        write(response, code, Map.of());
    }

    public void write(HttpServletResponse response, ErrorCode code, Map<String, Object> params) throws IOException {
        response.setStatus(code.status);
        response.setContentType(MediaType.APPLICATION_JSON_VALUE);
        response.setCharacterEncoding(StandardCharsets.UTF_8.name());
        response.getWriter().write(json.writeValueAsString(build(code, params, List.of())));
    }
}
