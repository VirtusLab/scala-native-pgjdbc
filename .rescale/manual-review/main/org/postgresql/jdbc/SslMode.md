# org/postgresql/jdbc/SslMode.java
Port: scala-native-jdbc-postgres/src/main/scala/org/postgresql/jdbc/SslMode.scala
Verdict: OK
Coverage: original 6 enum cases + 4 methods (requireEncryption, verifyCertificate, verifyPeerName, of), port 6 + 4; missing: none

## Findings
None.

## Accepted adaptations
- `boundary { ... break(...) }` replaces early `return` statements throughout `of()` — necessary because Scala 3 drops non-local returns from closures; marked by imports.
- Index-based `while` loop replaces `for (SslMode sslMode : VALUES)` in `of()` — marked with a comment at Scala line 69-70: calling `break` inside a for-comprehension closure on Scala Native would throw `boundary.Break` through the system unwinder (expensive); the while loop avoids that closure layer entirely.
- Companion object holds `VALUES` and `of()` as Scala statics — equivalent to Java `static` members; all callers are Scala so Java-interop access patterns are not a concern.
