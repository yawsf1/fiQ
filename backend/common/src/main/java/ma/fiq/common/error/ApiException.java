package ma.fiq.common.error;

import java.util.List;
import java.util.Map;

public class ApiException extends RuntimeException {
    public final ErrorCode code;
    public final transient Map<String, Object> params;
    public final transient List<ApiError.FieldError> fields;

    public ApiException(ErrorCode code) {
        this(code, Map.of());
    }

    public ApiException(ErrorCode code, Map<String, Object> params) {
        this(code, params, List.of());
    }

    public ApiException(ErrorCode code, Map<String, Object> params, List<ApiError.FieldError> fields) {
        super(code.name());
        this.code = code;
        this.params = params;
        this.fields = fields;
    }

    public static ApiException notFound() {
        return new ApiException(ErrorCode.NOT_FOUND);
    }

    /** A business-rule violation attached to one form field, same shape as a bean-validation failure. */
    public static ApiException field(String field, String code, String key, Map<String, Object> params) {
        return new ApiException(ErrorCode.VALIDATION_ERROR, Map.of(), List.of(new ApiError.FieldError(field, code, key, params)));
    }
}
