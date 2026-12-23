# org/postgresql/hostchooser/MultiHostChooser.java
Port: scala-native-jdbc-postgres/src/main/scala/org/postgresql/hostchooser/MultiHostChooser.scala
Verdict: S2
Coverage: original 6 methods (constructor, iterator, candidateIterator, getCandidateHosts, withReqStatus, append, rtrim), port 6; missing: none

## Findings
- [S2] Constructor try/catch split across two `val` initializers vs single combined try/catch in Java: in Java, both `HOST_RECHECK_SECONDS.getInt` and `LOAD_BALANCE_HOSTS.getBoolean` share one try/catch; in the Scala port each is wrapped in its own try/catch. Behavior is functionally identical (constructor throws `RuntimeException` if either call throws `PSQLException`; a successfully constructed object is indistinguishable from either version). This is a natural consequence of Scala's `val` initialization syntax (can't share a try/catch across two separate `val` initialisers without using `var`), but no explanatory comment is present. Impact: none in practice. Marked: no

## Accepted adaptations
- Static helper methods (`withReqStatus`, `append`, `rtrim`) moved to companion object — standard Scala equivalent of Java static members.
- `Arrays.asList(hostSpecs*)` — correct Scala varargs expansion equivalent to Java `Arrays.asList(hostSpecs)`.
- `Collections.shuffle(allHosts)` used instead of `static import shuffle(allHosts)` — same call, different import style.
- `rtrim` parameter renamed `size` -> `trimSize` to avoid potential name-shadowing confusion with the overridden `size()` method in the inner anonymous class — functionally equivalent, style improvement.
- `private[hostchooser]` visibility — correct Scala equivalent of Java package-private.
