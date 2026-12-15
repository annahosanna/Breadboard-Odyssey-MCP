package com.tarpit.odyssey;

import java.security.SecureRandom;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;

public final class ConnectionTracker {

  private final int maxGlobalConcurrent;
  private final int maxPerIpConcurrent;

  private final AtomicInteger globalInFlight = new AtomicInteger(0);
  private final ConcurrentHashMap<String, AtomicInteger> ipInFlight =
    new ConcurrentHashMap<>();
  private final ConcurrentHashMap<String, Long> activeConnectionKeys =
    new ConcurrentHashMap<>();
  private final SecureRandom rng = new SecureRandom();

  public ConnectionTracker(int maxGlobalConcurrent, int maxPerIpConcurrent) {
    this.maxGlobalConcurrent = maxGlobalConcurrent;
    this.maxPerIpConcurrent = maxPerIpConcurrent;
  }

  public String resolveConnectionId(String sourceIp, String providedNonce) {
    String cleanNonce =
      providedNonce != null && providedNonce.matches("[a-fA-F0-9]{8,32}")
        ? providedNonce
        : Long.toHexString(rng.nextLong() >>> 1) +
          Long.toHexString(rng.nextLong() >>> 1);
    return sourceIp + ":" + cleanNonce;
  }

  public boolean tryAcquire(String connectionId) {
    String sourceIp = extractIp(connectionId);

    // Enforce global ceiling
    int currentGlobal = globalInFlight.incrementAndGet();
    if (currentGlobal > maxGlobalConcurrent) {
      globalInFlight.decrementAndGet();
      return false;
    }

    // Enforce per-IP ceiling
    AtomicInteger ipCounter = ipInFlight.computeIfAbsent(sourceIp, k ->
      new AtomicInteger(0)
    );
    if (ipCounter.incrementAndGet() > maxPerIpConcurrent) {
      ipCounter.decrementAndGet();
      globalInFlight.decrementAndGet();
      return false;
    }

    // Prevent duplicate simultaneous requests using the exact same IP+nonce pair
    if (
      activeConnectionKeys.putIfAbsent(
        connectionId,
        System.currentTimeMillis()
      ) != null
    ) {
      ipCounter.decrementAndGet();
      globalInFlight.decrementAndGet();
      return false;
    }

    return true;
  }

  public void release(String connectionId) {
    if (activeConnectionKeys.remove(connectionId) != null) {
      globalInFlight.decrementAndGet();
      String sourceIp = extractIp(connectionId);
      ipInFlight.computeIfPresent(sourceIp, (k, counter) -> {
        int remaining = counter.decrementAndGet();
        return remaining <= 0 ? null : counter;
      });
    }
  }

  public int getGlobalInFlight() {
    return globalInFlight.get();
  }

  public Map<String, Long> getActiveConnectionKeys() {
    return Map.copyOf(activeConnectionKeys);
  }

  private String extractIp(String connectionId) {
    int idx = connectionId.lastIndexOf(':');
    return idx > 0 ? connectionId.substring(0, idx) : connectionId;
  }
}
