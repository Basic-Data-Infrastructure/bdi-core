package org.bdinetwork.asr.system;

import java.util.Collection;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;

import jakarta.enterprise.context.ApplicationScoped;
import jakarta.ws.rs.WebApplicationException;

import io.quarkus.test.Mock;

/// A fake [SystemProvisioner] for tests, tracking created clients in-memory.
@Mock
@ApplicationScoped
public class FakeSystemProvisioner implements SystemProvisioner {

    public record ClientRecord(UUID keycloakId, boolean enabled) {
        public ClientRecord(UUID keycloakId) {
            this(keycloakId, true);
        }
    }

    private final Map<UUID, ClientRecord> clients = new ConcurrentHashMap<>();
    private final AtomicInteger singleClientReads = new AtomicInteger();
    private final AtomicInteger bulkReads = new AtomicInteger();

    @Override
    public UUID createClient(UUID systemId, String name) {
        UUID keycloakId = UUID.randomUUID();
        clients.put(keycloakId, new ClientRecord(keycloakId));
        return keycloakId;
    }

    /// Answers a client that is not there with 404, as Keycloak's admin API does, so a caller's handling of an
    /// already-deleted client is exercised rather than silently skipped.
    @Override
    public void deleteClient(UUID keycloakClientId) {
        if (clients.remove(keycloakClientId) == null) {
            throw new WebApplicationException("Client not found", 404);
        }
    }

    @Override
    public String getClientSecret(UUID keycloakClientId) {
        if (!clients.containsKey(keycloakClientId)) {
            throw new WebApplicationException("Client not found", 404);
        }
        return "fake-secret-" + keycloakClientId;
    }

    @Override
    public boolean clientExists(UUID keycloakClientId) {
        singleClientReads.incrementAndGet();
        return clients.containsKey(keycloakClientId);
    }

    @Override
    public boolean isSuspended(UUID keycloakClientId) {
        singleClientReads.incrementAndGet();
        var record = clients.get(keycloakClientId);
        if (record == null) {
            throw new WebApplicationException("Client not found", 404);
        }
        return !record.enabled;
    }

    @Override
    public Map<UUID, Boolean> enabledFlags(Collection<UUID> keycloakClientIds) {
        bulkReads.incrementAndGet();
        var flags = new HashMap<UUID, Boolean>();
        for (UUID id : keycloakClientIds) {
            var record = clients.get(id);
            if (record != null) {
                flags.put(id, record.enabled);
            }
        }
        return flags;
    }

    @Override
    public void suspend(UUID keycloakClientId) {
        var record = clients.get(keycloakClientId);
        if (record == null) {
            throw new WebApplicationException("Client not found", 404);
        }
        clients.put(keycloakClientId, new ClientRecord(record.keycloakId, false));
    }

    @Override
    public void unsuspend(UUID keycloakClientId) {
        var record = clients.get(keycloakClientId);
        if (record == null) {
            throw new WebApplicationException("Client not found", 404);
        }
        clients.put(keycloakClientId, new ClientRecord(record.keycloakId, true));
    }

    public boolean hasClient(UUID keycloakClientId) {
        return clients.containsKey(keycloakClientId);
    }

    /// How many clients this fake holds, enabled or not.
    public int clientCount() {
        return clients.size();
    }

    /// How many single-client reads ([#clientExists], [#isSuspended]) ran since the last [#resetReadCounts].
    public int singleClientReads() {
        return singleClientReads.get();
    }

    /// How many bulk reads ([#enabledFlags]) ran since the last [#resetReadCounts].
    public int bulkReads() {
        return bulkReads.get();
    }

    public void resetReadCounts() {
        singleClientReads.set(0);
        bulkReads.set(0);
    }

    public void clear() {
        clients.clear();
    }
}
