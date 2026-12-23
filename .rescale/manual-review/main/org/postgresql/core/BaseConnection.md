# org/postgresql/core/BaseConnection.java
Port: scala-native-jdbc-postgres/src/main/scala/org/postgresql/core/BaseConnection.scala
Verdict: S2
Coverage: original 29 methods, port 30; missing: none

## Findings
- [S2] `getFastpathAPI(): Fastpath` (port line 109-110) vs original: method is absent from Java `BaseConnection`; it is declared only in `PGConnection` (the superinterface), which both the Java and Scala versions already include. The re-declaration in `BaseConnection` is redundant and unmarked. No observable behavior difference because any concrete implementation must supply it via `PGConnection` regardless. Marked: no

## Accepted adaptations
- `Object` return type of `getObject()` translated to `AnyRef` — idiomatic Scala equivalent.
- `@Nullable String` / `byte @Nullable []` parameters translated to `String | Null` / `Array[Byte] | Null` — standard Scala Native Nullable encoding.
- `@PolyNull` on `encodeString` translated to explicit union return `Array[Byte] | Null` — semantics preserved.
- Java `interface` translated to Scala `trait` — standard JVM-to-Scala-Native adaptation.
