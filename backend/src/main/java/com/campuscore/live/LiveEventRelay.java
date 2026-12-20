package com.campuscore.live;

import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;

@Component
public class LiveEventRelay {
    private final LiveHub hub;

    public LiveEventRelay(LiveHub hub) {
        this.hub = hub;
    }

    /** After commit, so a page that reloads on the event sees the new data. */
    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT, fallbackExecution = true)
    public void relay(LiveEvent e) {
        hub.send(e.userId(), e.payload());
    }
}
