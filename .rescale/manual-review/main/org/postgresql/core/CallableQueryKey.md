# org/postgresql/core/CallableQueryKey.java
Port: scala-native-jdbc-postgres/src/main/scala/org/postgresql/core/CallableQueryKey.scala
Verdict: S2
Coverage: original 3 methods (toString, hashCode, equals), port 3; missing: none

## Findings
- [S2] `class CallableQueryKey` (Scala, public) vs `class CallableQueryKey` (Java, package-private): The Java class has no access modifier, making it package-private (accessible only within `org.postgresql.core`). The Scala port is `public` by default; the equivalent would be `private[core] class CallableQueryKey`. This widens the public API surface for an internal cache-key class. Impact: external code can now reference or instantiate the type directly, though no behavioral logic changes. Marked: no

## Accepted adaptations
- `equals(o: Any)` instead of `equals(@Nullable Object o)`: `Any` is Scala's universal top type; the `@Nullable` annotation is a Checker Framework static hint with no runtime effect.
- `toString` uses string interpolation instead of char-literal concatenation; output is byte-for-byte identical.
