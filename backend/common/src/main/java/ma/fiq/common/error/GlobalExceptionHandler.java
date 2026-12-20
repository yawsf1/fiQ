package ma.fiq.common.error;

import jakarta.validation.ConstraintViolation;
import jakarta.validation.ConstraintViolationException;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.MessageSourceResolvable;
import org.springframework.dao.ConcurrencyFailureException;
import org.springframework.dao.DataAccessException;
import org.springframework.dao.DataAccessResourceFailureException;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.dao.QueryTimeoutException;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.transaction.CannotCreateTransactionException;
import org.springframework.web.HttpMediaTypeNotSupportedException;
import org.springframework.web.HttpRequestMethodNotSupportedException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.ServletRequestBindingException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.method.annotation.HandlerMethodValidationException;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;
import org.springframework.web.multipart.MaxUploadSizeExceededException;
import org.springframework.web.multipart.support.MissingServletRequestPartException;
import org.springframework.web.servlet.resource.NoResourceFoundException;

@RestControllerAdvice
public class GlobalExceptionHandler {
    private static final Logger log = LoggerFactory.getLogger(GlobalExceptionHandler.class);
    private final ErrorWriter writer;

    public GlobalExceptionHandler(ErrorWriter writer) {
        this.writer = writer;
    }

    @ExceptionHandler(ApiException.class)
    ResponseEntity<ApiError> api(ApiException e) {
        return respond(e.code, e.params, e.fields);
    }

    @ExceptionHandler(MethodArgumentNotValidException.class)
    ResponseEntity<ApiError> body(MethodArgumentNotValidException e) {
        List<ApiError.FieldError> fields = new ArrayList<>();
        for (var f : e.getBindingResult().getFieldErrors()) {
            Map<String, Object> attributes = Map.of();
            if (f.contains(ConstraintViolation.class)) {
                ConstraintViolation<?> violation = f.unwrap(ConstraintViolation.class);
                attributes = violation.getConstraintDescriptor().getAttributes();
            }
            fields.add(field(f.getField(), f.getCode(), attributes));
        }
        return respond(ErrorCode.VALIDATION_ERROR, Map.of(), fields);
    }

    @ExceptionHandler(HandlerMethodValidationException.class)
    ResponseEntity<ApiError> params(HandlerMethodValidationException e) {
        List<ApiError.FieldError> fields = new ArrayList<>();
        e.getParameterValidationResults().forEach(r -> r.getResolvableErrors().forEach(error ->
            fields.add(field(r.getMethodParameter().getParameterName(), code(error), Map.of()))));
        return respond(ErrorCode.VALIDATION_ERROR, Map.of(), fields);
    }

    @ExceptionHandler(ConstraintViolationException.class)
    ResponseEntity<ApiError> constraints(ConstraintViolationException e) {
        List<ApiError.FieldError> fields = e.getConstraintViolations().stream().map(v -> {
            String path = v.getPropertyPath().toString();
            return field(path.substring(path.lastIndexOf('.') + 1),
                v.getConstraintDescriptor().getAnnotation().annotationType().getSimpleName(), v.getConstraintDescriptor().getAttributes());
        }).toList();
        return respond(ErrorCode.VALIDATION_ERROR, Map.of(), fields);
    }

    @ExceptionHandler({HttpMessageNotReadableException.class, ServletRequestBindingException.class,
        MethodArgumentTypeMismatchException.class, MissingServletRequestPartException.class, IllegalArgumentException.class})
    ResponseEntity<ApiError> malformed(Exception e) {
        log.debug("Malformed request: {}", e.getClass().getSimpleName());
        return respond(ErrorCode.MALFORMED_REQUEST, Map.of(), List.of());
    }

    @ExceptionHandler(MaxUploadSizeExceededException.class)
    ResponseEntity<ApiError> tooLarge() {
        return respond(ErrorCode.PAYLOAD_TOO_LARGE, Map.of(), List.of());
    }

    @ExceptionHandler(HttpMediaTypeNotSupportedException.class)
    ResponseEntity<ApiError> mediaType() {
        return respond(ErrorCode.UNSUPPORTED_FILE, Map.of(), List.of());
    }

    @ExceptionHandler(HttpRequestMethodNotSupportedException.class)
    ResponseEntity<ApiError> method() {
        return respond(ErrorCode.METHOD_NOT_ALLOWED, Map.of(), List.of());
    }

    @ExceptionHandler(NoResourceFoundException.class)
    ResponseEntity<ApiError> missing() {
        return respond(ErrorCode.NOT_FOUND, Map.of(), List.of());
    }

    @ExceptionHandler(AccessDeniedException.class)
    ResponseEntity<ApiError> denied() {
        return respond(ErrorCode.ACCESS_DENIED, Map.of(), List.of());
    }

    @ExceptionHandler({DataIntegrityViolationException.class, ConcurrencyFailureException.class})
    ResponseEntity<ApiError> integrity(DataAccessException e) {
        log.warn("Integrity violation: {}", e.getMostSpecificCause().getClass().getSimpleName());
        return respond(ErrorCode.CONFLICT, Map.of(), List.of());
    }

    /** The database or Redis did not answer in time: trying again is the right advice. */
    @ExceptionHandler({DataAccessResourceFailureException.class, QueryTimeoutException.class, CannotCreateTransactionException.class})
    ResponseEntity<ApiError> storage(Exception e) {
        log.error("Storage did not answer: {}", e.getClass().getSimpleName());
        return respond(ErrorCode.SERVICE_UNAVAILABLE, Map.of(), List.of());
    }

    @ExceptionHandler(Exception.class)
    ResponseEntity<ApiError> unexpected(Exception e) {
        log.error("Unhandled exception", e);
        return respond(ErrorCode.INTERNAL_ERROR, Map.of(), List.of());
    }

    private ResponseEntity<ApiError> respond(ErrorCode code, Map<String, Object> params, List<ApiError.FieldError> fields) {
        return ResponseEntity.status(code.status).body(writer.build(code, params, fields));
    }

    private static String code(MessageSourceResolvable error) {
        String[] codes = error.getCodes();
        return codes == null || codes.length == 0 ? "Invalid" : codes[codes.length - 1];
    }

    /** Maps a constraint annotation to the public field code; the frontend uses the same names. */
    static ApiError.FieldError field(String field, String constraint, Map<String, Object> attributes) {
        Map<String, Object> params = new TreeMap<>();
        String code = switch (constraint == null ? "" : constraint) {
            case "NotNull", "NotBlank", "NotEmpty" -> "REQUIRED";
            case "Size" -> {
                int max = attributes.get("max") instanceof Integer m ? m : Integer.MAX_VALUE;
                int min = attributes.get("min") instanceof Integer m ? m : 0;
                if (max != Integer.MAX_VALUE) params.put("max", max);
                if (min > 0) params.put("min", min);
                yield min > 0 ? "LENGTH" : "MAX_LENGTH";
            }
            case "Email" -> "EMAIL";
            case "Min", "DecimalMin", "Positive", "PositiveOrZero" -> {
                if (attributes.get("value") != null) params.put("min", attributes.get("value"));
                yield "MIN";
            }
            case "Max", "DecimalMax" -> {
                if (attributes.get("value") != null) params.put("max", attributes.get("value"));
                yield "MAX";
            }
            default -> "INVALID";
        };
        String key = switch (code) {
            case "REQUIRED" -> "validation.required";
            case "LENGTH" -> "validation.length";
            case "MAX_LENGTH" -> "validation.maxLength";
            case "EMAIL" -> "validation.email";
            case "MIN" -> "validation.min";
            case "MAX" -> "validation.max";
            default -> "validation.invalid";
        };
        return new ApiError.FieldError(field, code, key, params);
    }
}
