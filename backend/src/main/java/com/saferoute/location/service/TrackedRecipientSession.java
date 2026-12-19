package com.saferoute.location.service;

import java.util.Objects;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentLinkedDeque;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.LongSupplier;

/**
 * Per-recipient WebSocket session enforcing:
 * - Strict authorization epoch equality (frameEpoch == expectedAuthEpoch == authoritativeEpoch)
 * - Async shutdown state machine: OPEN -> QUIESCING -> TRANSPORT_CLOSING -> DRAINED -> CLOSED (or UNKNOWN_UNRESOLVED)
 * - Idempotent per-write completion tracking preventing underflow on duplicate callbacks
 * - Mandatory underlying transport termination verification when pending async writes exist
 */
public class TrackedRecipientSession {

    public enum LifecycleState {
        OPEN,
        QUIESCING,
        TRANSPORT_CLOSING,
        DRAINED,
        CLOSED,
        UNKNOWN_UNRESOLVED
    }

    public interface TransportAdapter {
        CompletableFuture<Void> sendAsync(String payload);
        boolean closeWebSocketGracefully();
        boolean forceTerminateUnderlyingTransport();
        boolean isUnderlyingTransportTerminated();
        boolean cancellationGuaranteesNoEmission();
    }

    public static final class WriteHandle {
        private final UUID writeId = UUID.randomUUID();
        private final AtomicBoolean completed = new AtomicBoolean(false);

        public UUID getWriteId() {
            return writeId;
        }

        public boolean markCompletedOnce() {
            return completed.compareAndSet(false, true);
        }
    }

    private final UUID recipientSessionId;
    private final UUID shareId;
    private final UUID journeyId;
    private final long expectedAuthEpoch;
    private final TransportAdapter transport;
    private final AtomicReference<LifecycleState> state = new AtomicReference<>(LifecycleState.OPEN);
    private final ConcurrentLinkedDeque<String> outboundQueue = new ConcurrentLinkedDeque<>();
    private final AtomicInteger inFlightAsyncWrites = new AtomicInteger(0);

    public TrackedRecipientSession(
            UUID recipientSessionId,
            UUID shareId,
            UUID journeyId,
            long expectedAuthEpoch,
            TransportAdapter transport) {
        this.recipientSessionId = Objects.requireNonNull(recipientSessionId);
        this.shareId = Objects.requireNonNull(shareId);
        this.journeyId = Objects.requireNonNull(journeyId);
        this.expectedAuthEpoch = expectedAuthEpoch;
        this.transport = Objects.requireNonNull(transport);
    }

    public boolean trySubmitAndForward(Long frameAuthEpoch, String payload, LongSupplier authoritativeEpochSupplier) {
        if (state.get() != LifecycleState.OPEN) {
            return false;
        }
        if (frameAuthEpoch == null || frameAuthEpoch != expectedAuthEpoch) {
            initiateShutdown(false);
            return false;
        }
        long authoritativeEpoch;
        try {
            authoritativeEpoch = authoritativeEpochSupplier.getAsLong();
        } catch (Exception ex) {
            initiateShutdown(false);
            return false;
        }
        if (authoritativeEpoch != expectedAuthEpoch) {
            initiateShutdown(false);
            return false;
        }
        if (state.get() != LifecycleState.OPEN) {
            return false;
        }

        outboundQueue.addLast(payload);
        String next = outboundQueue.pollFirst();
        if (next == null || state.get() != LifecycleState.OPEN) {
            return false;
        }

        WriteHandle handle = new WriteHandle();
        inFlightAsyncWrites.incrementAndGet();
        if (state.get() != LifecycleState.OPEN) {
            completeWriteOnce(handle);
            return false;
        }

        try {
            CompletableFuture<Void> future = transport.sendAsync(next);
            future.whenComplete((v, ex) -> completeWriteOnce(handle));
            return true;
        } catch (Exception ex) {
            completeWriteOnce(handle);
            return false;
        }
    }

    public void completeWriteOnce(WriteHandle handle) {
        if (handle.markCompletedOnce()) {
            inFlightAsyncWrites.updateAndGet(cur -> Math.max(0, cur - 1));
        }
    }

    /**
     * Executes OPEN -> QUIESCING -> TRANSPORT_CLOSING -> DRAINED -> CLOSED (or UNKNOWN_UNRESOLVED).
     * Returns true ONLY if CLOSED was cleanly verified.
     */
    public boolean initiateShutdown(boolean removeRegistryCallbackExecuted) {
        state.compareAndSet(LifecycleState.OPEN, LifecycleState.QUIESCING);
        outboundQueue.clear();

        if (state.get() == LifecycleState.CLOSED) {
            return true;
        }
        state.compareAndSet(LifecycleState.QUIESCING, LifecycleState.TRANSPORT_CLOSING);

        transport.closeWebSocketGracefully();

        boolean pendingWritesExist = inFlightAsyncWrites.get() > 0;
        if (pendingWritesExist) {
            if (!transport.cancellationGuaranteesNoEmission()) {
                boolean terminated = transport.forceTerminateUnderlyingTransport()
                        && transport.isUnderlyingTransportTerminated();
                if (!terminated) {
                    state.set(LifecycleState.UNKNOWN_UNRESOLVED);
                    return false;
                }
            }
            // Transport terminated; resolve remaining pending write counter safely
            inFlightAsyncWrites.set(0);
        } else {
            if (!transport.isUnderlyingTransportTerminated()) {
                boolean terminated = transport.forceTerminateUnderlyingTransport()
                        && transport.isUnderlyingTransportTerminated();
                if (!terminated) {
                    state.set(LifecycleState.UNKNOWN_UNRESOLVED);
                    return false;
                }
            }
        }

        if (!outboundQueue.isEmpty() || inFlightAsyncWrites.get() != 0) {
            state.set(LifecycleState.UNKNOWN_UNRESOLVED);
            return false;
        }

        state.set(LifecycleState.DRAINED);
        if (!removeRegistryCallbackExecuted) {
            // Caller (registry) will finalize CLOSED after registry removal
            return true;
        }
        return markClosedAfterRegistryRemoval();
    }

    public boolean markClosedAfterRegistryRemoval() {
        if (state.get() != LifecycleState.DRAINED) {
            return false;
        }
        if (!outboundQueue.isEmpty() || inFlightAsyncWrites.get() != 0) {
            state.set(LifecycleState.UNKNOWN_UNRESOLVED);
            return false;
        }
        state.set(LifecycleState.CLOSED);
        return true;
    }

    public UUID getRecipientSessionId() { return recipientSessionId; }
    public UUID getShareId() { return shareId; }
    public UUID getJourneyId() { return journeyId; }
    public long getExpectedAuthEpoch() { return expectedAuthEpoch; }
    public LifecycleState getState() { return state.get(); }
    public int getInFlightAsyncWrites() { return inFlightAsyncWrites.get(); }
    public int getQueuedCount() { return outboundQueue.size(); }
}
