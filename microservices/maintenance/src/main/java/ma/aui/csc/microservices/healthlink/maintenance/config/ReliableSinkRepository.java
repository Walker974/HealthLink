package ma.aui.csc.microservices.healthlink.maintenance.config;

import org.springframework.context.annotation.Primary;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import com.fasterxml.jackson.databind.JsonNode;

import io.microhooks.internal.SinkRepository;
import io.microhooks.internal.util.SinkHelper;
import jakarta.persistence.EntityManager;
import jakarta.persistence.NoResultException;
import jakarta.persistence.PersistenceContext;

/**
 * The repository Microhooks uses to create / update / delete our copies (HospitalCopy, EquipmentCopy).
 *
 * Why this class exists: in Microhooks' Spring extension, SpringSinkRepository.update(...) always
 * returns false, even when the update worked. Microhooks then believes the copy is missing and tries
 * to create it a second time, which fails on the unique microhooksSourceId and prints an error on
 * every update.
 *
 * We do NOT modify the professor's framework. We use Inversion of Control instead: we give Spring a
 * second SinkRepository marked @Primary, and Spring injects ours into Microhooks instead of the
 * default one. Same work (we reuse Microhooks' own SinkHelper), correct return value.
 */
@Component
@Primary
public class ReliableSinkRepository implements SinkRepository {

    @PersistenceContext
    private EntityManager em;

    private final SinkHelper sinkHelper = new SinkHelper();

    @Override
    @Transactional
    public void create(Object sinkEntity, long sourceId) {
        sinkHelper.create(sinkEntity, sourceId, em);   // sets microhooksSourceId, then saves the copy
    }

    @Override
    @Transactional
    public boolean update(Class<?> sinkEntityClass, JsonNode payload, long sourceId) {
        try {
            return sinkHelper.update(sinkEntityClass, payload, sourceId, em);   // true = copy found and updated
        } catch (NoResultException missing) {
            return false;   // no copy yet (e.g. created before this service existed): Microhooks will create it
        } catch (Exception e) {
            throw new IllegalStateException("Could not update copy of source record " + sourceId, e);
        }
    }

    @Override
    @Transactional
    public void delete(Class<?> sinkEntityClass, long sourceId) {
        try {
            sinkHelper.delete(sinkEntityClass, sourceId, em);
        } catch (NoResultException alreadyGone) {
            // nothing to delete
        }
    }
}
