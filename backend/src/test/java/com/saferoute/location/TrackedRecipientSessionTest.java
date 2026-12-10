package com.saferoute.location;

import com.saferoute.location.service.TrackedRecipientSession;
import org.junit.jupiter.api.Test;

import java.util.UUID;
import java.util.concurrent.CompletableFuture;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class TrackedRecipientSessionTest {

    private static class StubTransport implements TrackedRecipientSession.TransportAdapter {
        CompletableFuture<Void> nextFuture = CompletableFuture.completedFuture(null);
        boolean forceTerminateResult = true;
        boolean terminated = false;
        boolean cancellationGuaranteesNoEmission = false;
        int sendCount = 0;

        @Override
        public CompletableFuture<Void> sendAsync(String payload) {
            sendCount++;
            return nextFuture;
        }

        @Override
        public boolean closeWebSocketGracefully() {
            return true;
        }

        @Override
        public boolean forceTerminateUnderlyingTransport() {
            if (forceTerminateResult) {
                terminated = true;
            }
            return forceTerminateResult;
        }

        @Override
        public boolean isUnderlyingTransportTerminated() {
            return terminated;
        }

        @Override
        public boolean cancellationGuaranteesNoEmission() {
            return cancellationGuaranteesNoEmission;
        }
    }

    @Test
    void enforcesStrictEpochEqualityRejectingHigherOrMissingEpochs() {
        StubTransport transport = new StubTransport();
        TrackedRecipientSession session = new TrackedRecipientSession(
                UUID.randomUUID(), UUID.randomUUID(), UUID.randomUUID(), 2L, transport);

        assertTrue(session.trySubmitAndForward(2L, "ok", () -> 2L));
        assertFalse(session.trySubmitAndForward(3L, "higher", () -> 2L));
        assertEquals(1, transport.sendCount);
        assertEquals(TrackedRecipientSession.LifecycleState.DRAINED, session.getState());

        TrackedRecipientSession session2 = new TrackedRecipientSession(
                UUID.randomUUID(), UUID.randomUUID(), UUID.randomUUID(), 2L, new StubTransport());
        assertFalse(session2.trySubmitAndForward(null, "missing", () -> 2L));
    }

    @Test
    void duplicateAsyncCallbackDoesNotUnderflowCounter() {
        StubTransport transport = new StubTransport();
        CompletableFuture<Void> pending = new CompletableFuture<>();
        transport.nextFuture = pending;
        TrackedRecipientSession session = new TrackedRecipientSession(
                UUID.randomUUID(), UUID.randomUUID(), UUID.randomUUID(), 1L, transport);

        TrackedRecipientSession.WriteHandle h = new TrackedRecipientSession.WriteHandle();
        session.completeWriteOnce(h);
        session.completeWriteOnce(h);
        assertEquals(0, session.getInFlightAsyncWrites());
    }

    @Test
    void pendingWriteRequiresUnderlyingTransportTerminationAndWithholdsAckOnFailure() {
        StubTransport transport = new StubTransport();
        transport.nextFuture = new CompletableFuture<>(); // stays pending
        transport.forceTerminateResult = false;
        transport.terminated = false;

        TrackedRecipientSession session = new TrackedRecipientSession(
                UUID.randomUUID(), UUID.randomUUID(), UUID.randomUUID(), 1L, transport);
        assertTrue(session.trySubmitAndForward(1L, "frame-1", () -> 1L));
        assertEquals(1, session.getInFlightAsyncWrites());

        boolean closedOk = session.initiateShutdown(true);
        assertFalse(closedOk);
        assertEquals(TrackedRecipientSession.LifecycleState.UNKNOWN_UNRESOLVED, session.getState());
    }

    @Test
    void verifiedTransportTerminationTransitionsToClosed() {
        StubTransport transport = new StubTransport();
        transport.nextFuture = new CompletableFuture<>(); // stays pending until transport closed
        transport.forceTerminateResult = true;

        TrackedRecipientSession session = new TrackedRecipientSession(
                UUID.randomUUID(), UUID.randomUUID(), UUID.randomUUID(), 1L, transport);
        assertTrue(session.trySubmitAndForward(1L, "frame-1", () -> 1L));

        boolean closedOk = session.initiateShutdown(true);
        assertTrue(closedOk);
        assertEquals(TrackedRecipientSession.LifecycleState.CLOSED, session.getState());
        assertEquals(0, session.getInFlightAsyncWrites());
    }
}
