package com.saferoute.location.service;

import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

@Service
public class RecipientWebSocketRegistry {

    private final Map<UUID, TrackedRecipientSession> sessionsByRsid = new ConcurrentHashMap<>();

    public void register(TrackedRecipientSession session) {
        sessionsByRsid.put(session.getRecipientSessionId(), session);
    }

    public TrackedRecipientSession getByRsid(UUID rsid) {
        return sessionsByRsid.get(rsid);
    }

    public List<TrackedRecipientSession> getByShareId(UUID shareId) {
        List<TrackedRecipientSession> result = new ArrayList<>();
        for (TrackedRecipientSession s : sessionsByRsid.values()) {
            if (s.getShareId().equals(shareId)) {
                result.add(s);
            }
        }
        return result;
    }

    public boolean shutdownAndVerifyZeroPendingForShare(UUID shareId) {
        List<TrackedRecipientSession> matching = getByShareId(shareId);
        boolean allClosed = true;
        for (TrackedRecipientSession session : matching) {
            boolean drained = session.initiateShutdown(false);
            sessionsByRsid.remove(session.getRecipientSessionId());
            if (!drained || !session.markClosedAfterRegistryRemoval()) {
                allClosed = false;
            }
        }
        return allClosed && getByShareId(shareId).isEmpty();
    }

    public void remove(UUID rsid) {
        sessionsByRsid.remove(rsid);
    }

    public int activeCount() {
        return sessionsByRsid.size();
    }
}
