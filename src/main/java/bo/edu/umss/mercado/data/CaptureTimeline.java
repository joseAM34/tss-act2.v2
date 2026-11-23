package bo.edu.umss.mercado.data;

import java.time.Instant;
import java.time.InstantSource;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.time.temporal.ChronoUnit;

/** Ordena capturas y cortes del monolito con la precisión que conserva la base de datos. */
public final class CaptureTimeline {
    private static final CaptureTimeline SYSTEM = new CaptureTimeline(InstantSource.system());

    private final InstantSource source;
    private Instant last = Instant.MIN;

    CaptureTimeline(InstantSource source) {
        this.source = source;
    }

    public static OffsetDateTime now() {
        return SYSTEM.next();
    }

    synchronized OffsetDateTime next() {
        Instant current = source.instant().truncatedTo(ChronoUnit.MICROS);
        last = current.isAfter(last) ? current : last.plus(1, ChronoUnit.MICROS);
        return last.atOffset(ZoneOffset.UTC);
    }
}
