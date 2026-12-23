# org/postgresql/core/CachedQueryCreateAction.java
Port: scala-native-jdbc-postgres/src/main/scala/org/postgresql/core/CachedQueryCreateAction.scala
Verdict: S3
Coverage: original 1 method (`create`), port 1; missing: none

## Findings
- [S3] Assertion on `key` type removed: Java `assert key instanceof String || key instanceof BaseQueryKey` is absent. Marked: yes — comment on lines 29-31 of the port explains that Java assertions are disabled by default (`-ea` required) while Scala's `assert` always runs, so a faithful lift would impose a production overhead not present in Java.

## Accepted adaptations
- Assertion removed with explanation (see Findings above); semantics in production are identical (assertion never fires in Java production deploys).
- `EMPTY_RETURNING` static field moved to companion object — standard Scala idiom, same runtime semantics.
- `returningColumns*` varargs spread — correct Scala 3 syntax for passing an `Array` as a varargs argument; equivalent to Java's direct array pass.
- Package-private Java class mapped to `private[core]` — equivalent visibility.
