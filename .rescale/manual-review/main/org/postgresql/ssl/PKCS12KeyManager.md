# ssl/PKCS12KeyManager.java
Port: scala-native-jdbc-postgres/src/main/scala/org/postgresql/ssl/PKCS12KeyManager.scala
Verdict: S2
Coverage: original 3 methods, port 3; missing: none

## Findings
- [S2] `loadKeyStore()` try-with-resources → manual try/finally (Scala line 90–127) vs Java line 91–117: Java's `try (ResourceLock ignore = lock.obtain())` suppresses any exception thrown by `close()` when the body also throws; Scala's `try { … } finally { ignore.close() }` lets `close()`'s exception propagate and swallow the body's exception. No comment marks this restructuring. Impact: negligible in practice (ResourceLock.close() releases a mutex and does not throw), but the exception-propagation contract differs from the original. Marked: no

## Accepted adaptations
- `@Nullable` return types expressed as Scala 3 union types (`Array[X509Certificate] | Null`, `PrivateKey | Null`).
- For-enhanced-loop with post-increment replaced by idiomatic Scala for-comprehension with `i += 1` (identical semantics).
- `(KeyStore.PrivateKeyEntry) keyStore.getEntry(...)` Java cast replaced by `.asInstanceOf[KeyStore.PrivateKeyEntry]` (identical semantics).
- `keystoreLoaded` package-private visibility expressed as `private[ssl]` (equivalent access scope).
- Constructor body split across field initializers in Scala primary constructor (same initialization order and semantics).
