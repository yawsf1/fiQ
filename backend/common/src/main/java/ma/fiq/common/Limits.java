package ma.fiq.common;

/**
 * Single source of truth for input constraints. Request DTOs reference these constants, springdoc publishes
 * them in OpenAPI and the frontend generates its validation rules from that document.
 */
public final class Limits {
    private Limits() {}

    public static final int MESSAGE_MIN = 3;
    public static final int MESSAGE_MAX = 2000;
    public static final int QUESTION_MAX = 300;
    public static final int URL_MAX = 2048;
    public static final int PHONE_MAX = 24;
    public static final int RIB_MAX = 34;
    public static final int INDICATOR_MAX = URL_MAX;
    public static final int NOTE_MAX = 500;
    public static final int NAME_MIN = 2;
    public static final int NAME_MAX = 80;
    public static final int EMAIL_MAX = 254;
    public static final int PASSWORD_MIN = 10;
    public static final int PASSWORD_MAX = 128;
    public static final int TOKEN_MAX = 128;
    public static final int IMAGE_BYTES = 6 * 1024 * 1024;
    public static final int AUDIO_BYTES = 8 * 1024 * 1024;
    public static final int IMAGE_SIDE_MAX = 8000;
    public static final int PAGE_SIZE_MAX = 100;
    /** Regions with fewer independent reporters than this are never broken out publicly. */
    public static final int K_ANONYMITY = 3;
}
