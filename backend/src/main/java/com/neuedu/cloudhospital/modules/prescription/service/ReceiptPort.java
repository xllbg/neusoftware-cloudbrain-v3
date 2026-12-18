package com.neuedu.cloudhospital.modules.prescription.service;

import java.util.function.Supplier;

/** Adapter point for group 1's transactional sys_idempotency capability.
 * Same actor/operation/key + same request must replay the saved result.
 * A changed request under the same key must fail with 409.
 */
public interface ReceiptPort {
    // Authenticated lookup before invoking a model. Same key with a different request must fail.
    <T> java.util.Optional<T> replay(long userId, String operation, String key, Object request, Class<T> type);

    <T> T once(long userId, String operation, String key, Object request, Class<T> type, Supplier<T> write);
}
