package bo.edu.umss.mercado.data;

import java.time.Instant;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class CaptureTimelineTest {
    @Test
    void successiveEventsKeepTheirOrderWhenTheWallClockRepeatsOrMovesBack() {
        var wallClock = new AtomicReference<>(Instant.parse("2026-11-23T16:45:49.156567800Z"));
        var timeline = new CaptureTimeline(wallClock::get);

        assertThat(timeline.next().toInstant()).isEqualTo(Instant.parse("2026-11-23T16:45:49.156567Z"));
        assertThat(timeline.next().toInstant()).isEqualTo(Instant.parse("2026-11-23T16:45:49.156568Z"));

        wallClock.set(wallClock.get().minusMillis(1));
        assertThat(timeline.next().toInstant()).isEqualTo(Instant.parse("2026-11-23T16:45:49.156569Z"));

        wallClock.set(Instant.parse("2026-11-23T16:45:50Z"));
        assertThat(timeline.next().toInstant()).isEqualTo(wallClock.get());
    }
}
