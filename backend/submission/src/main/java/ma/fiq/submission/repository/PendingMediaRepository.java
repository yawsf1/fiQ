package ma.fiq.submission.repository;



import java.util.Optional;
import java.util.UUID;
import ma.fiq.submission.model.Dto.*;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

/** Pictures and voice notes, only until they have been read. */
@Repository
public class PendingMediaRepository {
    private final JdbcClient jdbc;

    public PendingMediaRepository(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    public void save(UUID submissionId, String mime, byte[] bytes) {
        jdbc.sql("insert into pending_media(submission_id, mime, bytes) values (?, ?, ?)").params(submissionId, mime, bytes).update();
    }

    public Optional<byte[]> find(UUID submissionId) {
        return jdbc.sql("select bytes from pending_media where submission_id = ?").param(submissionId).query((r, n) -> r.getBytes(1)).optional();
    }

    public void delete(UUID submissionId) {
        jdbc.sql("delete from pending_media where submission_id = ?").param(submissionId).update();
    }

    public void deleteRead() {
        jdbc.sql("delete from pending_media m using submission s where s.id = m.submission_id and s.status not in ('RECEIVED', 'ANALYZING')").update();
    }
}
