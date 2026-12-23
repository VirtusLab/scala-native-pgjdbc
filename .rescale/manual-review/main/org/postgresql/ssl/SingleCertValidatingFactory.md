# ssl/SingleCertValidatingFactory.java
Port: scala-native-jdbc-postgres/src/main/scala/org/postgresql/ssl/SingleCertValidatingFactory.scala
Verdict: OK
Coverage: original 5 methods, port 5; missing: none

## Findings
None.

## Accepted adaptations
- Classpath loading branch: `Thread.currentThread().getContextClassLoader()` will always return null on
  Scala Native, so pgjdbc's own fallback path (`getClass().getResourceAsStream`) runs, which locates
  resources embedded at link time via `nativeConfig.withEmbedResources`. Both branches are preserved
  verbatim and the comment at line 57-59 explains the Native-specific behavior. Marked.
- `ks.load(null: KeyStore.LoadStoreParameter)` vs Java `ks.load(null)`: Scala requires explicit
  disambiguation of the overloaded `load` call; both resolve to the same `load(KeyStore.LoadStoreParameter)`
  overload and the behavior is identical.
- `SingleCertTrustManager` is moved to the companion object (Scala idiom for nested static classes);
  visibility is preserved as `private[ssl]` (equivalent to Java package-private).
- The iterator-based while loop in `SingleCertTrustManager` replaces the enhanced for+break; semantics
  are identical (stops at first `X509TrustManager` found).
