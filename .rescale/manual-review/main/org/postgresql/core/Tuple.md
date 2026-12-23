# org/postgresql/core/Tuple.java
Port: scala-native-jdbc-postgres/src/main/scala/org/postgresql/core/Tuple.scala
Verdict: S2
Coverage: original 7 methods, port 7; missing: none

## Findings
- [S2] `val data` (public) vs `final byte[] @Nullable [] data` (package-private): The Java field carries no access modifier, making it package-private. The Scala port declares it as `val data`, which is public by default. This widens the visibility of the internal data array from package-private to fully public, expanding the API surface unnecessarily. No comment in the port explains why the stricter package-private scoping was not preserved (e.g. via `private[core]`). Impact: external callers outside `org.postgresql.core` can now read the raw byte arrays directly, bypassing the `get(index)` accessor. Marked: no

## Accepted adaptations
- `Array[Array[Byte] | Null]` used in place of `byte[] @Nullable []` — idiomatic Scala 3 / Scala Native nullable representation, no behavior difference.
- `System.arraycopy` retained as-is in `copy` — correct cross-platform shim available on Scala Native.
