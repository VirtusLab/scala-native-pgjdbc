# ssl/MakeSSL.java
Port: scala-native-jdbc-postgres/src/main/scala/org/postgresql/ssl/MakeSSL.scala
Verdict: S3
Coverage: original 2 methods (convert, verifyPeerName), port 2; missing: none

## Findings
None.

## Accepted adaptations
- [S3] `MakeSSL extends ObjectFactory` → empty `class MakeSSL` + `object MakeSSL`: Scala Native has no
  inheritance-based static dispatch, so `ObjectFactory.instantiate(...)` is called directly on the companion
  object instead of via `this`. Marked by comment at lines 24–25 of the port.
- [S3] `instanceof LibPQFactory` guard replaced by a pattern-match `case f: LibPQFactory =>` — idiomatic
  Scala equivalent, identical runtime semantics.
- [S3] `Logger.getLogger(MakeSSL.class.getName())` → `Logger.getLogger(classOf[MakeSSL].getName)` — identical.
