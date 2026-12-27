package ma.fiq.submission.service.analysis;



import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.Locale;
import java.util.Optional;
import java.util.concurrent.Semaphore;
import java.util.concurrent.TimeUnit;
import java.util.regex.Pattern;
import javax.imageio.ImageIO;
import ma.fiq.common.Limits;
import ma.fiq.common.error.ApiException;
import ma.fiq.common.error.ErrorCode;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.core.io.ByteArrayResource;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.util.LinkedMultiValueMap;
import org.springframework.web.client.RestClient;

/** Turns uploads into text. Type is decided by file signature; the client's MIME type and name are ignored. */
public class MediaReader {
    private static final Logger log = LoggerFactory.getLogger(MediaReader.class);
    private final Semaphore ocrSlots = new Semaphore(2);
    private final boolean ocr;
    private final RestClient speech;
    private final String speechModel;

    public MediaReader(String speechUrl, String speechKey, String speechModel) {
        this.ocr = tesseractAvailable();
        this.speechModel = speechModel;
        if (speechKey == null || speechKey.isBlank()) {
            this.speech = null;
        } else {
            var factory = new JdkClientHttpRequestFactory();
            factory.setReadTimeout(Duration.ofSeconds(30));
            this.speech = RestClient.builder().baseUrl(speechUrl).requestFactory(factory).defaultHeaders(h -> h.setBearerAuth(speechKey)).build();
        }
    }

    public boolean ocrAvailable() {
        return ocr;
    }

    public boolean speechAvailable() {
        return speech != null;
    }

    public static String imageType(byte[] b) {
        if (starts(b, 0, 0x89, 'P', 'N', 'G', 0x0D, 0x0A, 0x1A, 0x0A)) return "png";
        if (starts(b, 0, 0xFF, 0xD8, 0xFF)) return "jpeg";
        throw new ApiException(ErrorCode.UNSUPPORTED_FILE);
    }

    public static String audioType(byte[] b) {
        if (starts(b, 0, 'O', 'g', 'g', 'S')) return "ogg";
        if (starts(b, 0, 'I', 'D', '3') || (b.length > 1 && (b[0] & 0xff) == 0xFF && (b[1] & 0xE0) == 0xE0)) return "mp3";
        if (starts(b, 4, 'f', 't', 'y', 'p')) return "m4a";
        if (starts(b, 0, 'R', 'I', 'F', 'F') && starts(b, 8, 'W', 'A', 'V', 'E')) return "wav";
        if (starts(b, 0, 0x1A, 0x45, 0xDF, 0xA3)) return "webm";
        throw new ApiException(ErrorCode.UNSUPPORTED_FILE);
    }

    private static boolean starts(byte[] b, int offset, int... signature) {
        if (b.length < offset + signature.length) return false;
        for (int i = 0; i < signature.length; i++) if ((b[offset + i] & 0xff) != signature[i]) return false;
        return true;
    }

    /** Reads dimensions from the header before decoding, so a decompression bomb is refused cheaply. */
    public static void validateImage(byte[] bytes) {
        String type = imageType(bytes);
        try (var in = ImageIO.createImageInputStream(new ByteArrayInputStream(bytes))) {
            var readers = ImageIO.getImageReadersByFormatName(type);
            if (!readers.hasNext()) throw new ApiException(ErrorCode.UNSUPPORTED_FILE);
            var reader = readers.next();
            try {
                reader.setInput(in);
                long w = reader.getWidth(0);
                long h = reader.getHeight(0);
                if (w < 40 || h < 40 || w > Limits.IMAGE_SIDE_MAX || h > Limits.IMAGE_SIDE_MAX || w * h > 24_000_000) throw new ApiException(ErrorCode.UNSUPPORTED_FILE);
            } finally {
                reader.dispose();
            }
        } catch (IOException | IndexOutOfBoundsException e) {
            throw new ApiException(ErrorCode.UNSUPPORTED_FILE);
        }
    }

    /** Re-encodes the pixels, which drops metadata and anything appended to the file, then runs Tesseract on the copy. */
    public Optional<String> readImage(byte[] bytes) {
        if (!ocr) return Optional.empty();
        Path file = null;
        boolean slot = false;
        try {
            slot = ocrSlots.tryAcquire(20, TimeUnit.SECONDS);
            if (!slot) return Optional.empty();
            BufferedImage image = ImageIO.read(new ByteArrayInputStream(bytes));
            if (image == null) return Optional.empty();
            // Letters from an ordinary screen are too small for Tesseract, which then skips whole lines.
            int zoom = image.getWidth() < SMALL && image.getHeight() < 2 * SMALL ? 2 : 1;
            BufferedImage clean = new BufferedImage(zoom * image.getWidth(), zoom * image.getHeight(), BufferedImage.TYPE_BYTE_GRAY);
            var g = clean.createGraphics();
            g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BICUBIC);
            g.drawImage(image, 0, 0, clean.getWidth(), clean.getHeight(), java.awt.Color.WHITE, null);
            g.dispose();
            file = Files.createTempFile("ocr", ".png");
            ImageIO.write(clean, "png", file.toFile());
            Process p = new ProcessBuilder("tesseract", file.toString(), "stdout", "-l", "ara+fra+eng", "--psm", "6").redirectError(ProcessBuilder.Redirect.DISCARD).start();
            if (!p.waitFor(25, TimeUnit.SECONDS)) {
                p.destroyForcibly();
                return Optional.empty();
            }
            String text = tidy(new String(p.getInputStream().readNBytes(64 * 1024), StandardCharsets.UTF_8));
            return text.replaceAll("[^\\p{L}\\p{N}]", "").length() < 6 ? Optional.empty() : Optional.of(text);
        } catch (IOException e) {
            log.warn("OCR failed: {}", e.getClass().getSimpleName());
            return Optional.empty();
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return Optional.empty();
        } finally {
            if (slot) ocrSlots.release();
            if (file != null) {
                try {
                    Files.deleteIfExists(file);
                } catch (IOException e) {
                    log.warn("Could not remove a temporary image");
                }
            }
        }
    }

    private static final int SMALL = 1000;
    private static final Pattern BROKEN_LINK = Pattern.compile("(?i)((?:https?://|www\\.)[^\\s]*[-/.=])\\s*\\n\\s*(?=[a-z0-9])");
    private static final Pattern NUMBER_LAST = Pattern.compile("(?m)^(.*\\p{IsArabic}.*?) \\.(\\d{1,2})$");

    /** Undoes what a picture does to text: links cut at the edge of a bubble, list numbers read after an Arabic line, invisible marks. */
    public static String tidy(String read) {
        String text = read.replaceAll("[\\u200E\\u200F\\u202A-\\u202E\\u2066-\\u2069\\f]", "").replaceAll("[ \\t]+", " ").replaceAll(" ?\\n(?: ?\\n)*", "\n").strip();
        return NUMBER_LAST.matcher(BROKEN_LINK.matcher(text).replaceAll("$1")).replaceAll("$2. $1");
    }

    private static final Pattern WORD = Pattern.compile("[\\p{L}\\p{N}]+");

    private record Transcript(String text) {}

    public Optional<String> transcribe(byte[] bytes) {
        if (speech == null) return Optional.empty();
        String type = audioType(bytes);
        var form = new LinkedMultiValueMap<String, Object>();
        form.add("model", speechModel);
        form.add("response_format", "json");
        form.add("file", new ByteArrayResource(bytes) {
            @Override
            public String getFilename() {
                return "note." + type;
            }
        });
        try {
            Transcript t = speech.post().uri("/audio/transcriptions").body(form).retrieve().body(Transcript.class);
            return t == null || !audible(t.text()) ? Optional.empty() : Optional.of(t.text().strip());
        } catch (RuntimeException e) {
            log.warn("Transcription failed: {}", e.getClass().getSimpleName());
            return Optional.empty();
        }
    }

    /**
     * Speech models invent a polite phrase or a subtitle credit when they hear nothing. Judging that would call an unheard note safe,
     * so anything this short goes back to the person, who is asked what was said.
     */
    public static boolean audible(String text) {
        return text != null && !text.toLowerCase(Locale.ROOT).contains("amara.org") && WORD.matcher(text).results().count() >= 4;
    }

    private static boolean tesseractAvailable() {
        try {
            Process p = new ProcessBuilder("tesseract", "--version").redirectErrorStream(true).start();
            return p.waitFor(5, TimeUnit.SECONDS) && p.exitValue() == 0;
        } catch (IOException e) {
            return false;
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return false;
        }
    }
}
