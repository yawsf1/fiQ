package ma.fiq.common.error;

/** Stable machine-readable codes. {@link #key} is the translation key used by both backend and frontend. */
public enum ErrorCode {
    VALIDATION_ERROR(422, "error.validation"),
    MALFORMED_REQUEST(400, "error.malformed"),
    UNAUTHENTICATED(401, "error.unauthenticated"),
    INVALID_CREDENTIALS(401, "error.invalidCredentials"),
    EMAIL_NOT_VERIFIED(403, "error.emailNotVerified"),
    ACCOUNT_LOCKED(423, "error.accountLocked"),
    ACCOUNT_SUSPENDED(403, "error.accountSuspended"),
    ACCESS_DENIED(403, "error.accessDenied"),
    CSRF_REJECTED(403, "error.csrf"),
    INVALID_TOKEN(400, "error.invalidToken"),
    INVALID_API_KEY(401, "error.invalidApiKey"),
    MISSING_SCOPE(403, "error.missingScope"),
    NOT_FOUND(404, "error.notFound"),
    METHOD_NOT_ALLOWED(405, "error.methodNotAllowed"),
    CONFLICT(409, "error.conflict"),
    EMAIL_TAKEN(409, "error.emailTaken"),
    ALREADY_MEMBER(409, "error.alreadyMember"),
    LAST_OWNER(409, "error.lastOwner"),
    INVALID_STATE(409, "error.invalidState"),
    PAYLOAD_TOO_LARGE(413, "error.payloadTooLarge"),
    UNSUPPORTED_FILE(415, "error.unsupportedFile"),
    RATE_LIMITED(429, "error.rateLimited"),
    QUOTA_EXCEEDED(429, "error.quotaExceeded"),
    PLAN_LIMIT(402, "error.planLimit"),
    SERVICE_UNAVAILABLE(503, "error.serviceUnavailable"),
    INTERNAL_ERROR(500, "error.internal");

    public final int status;
    public final String key;

    ErrorCode(int status, String key) {
        this.status = status;
        this.key = key;
    }
}
