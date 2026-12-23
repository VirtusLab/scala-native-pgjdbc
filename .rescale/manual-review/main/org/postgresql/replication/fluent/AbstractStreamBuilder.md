# org/postgresql/replication/fluent/AbstractStreamBuilder.java
Port: scala-native-jdbc-postgres/src/main/scala/org/postgresql/replication/fluent/AbstractStreamBuilder.scala
Verdict: S3
Coverage: original 4 methods, port 4 methods; missing: none

## Findings

None.

## Accepted adaptations

- `private static final int DEFAULT_STATUS_INTERVAL` → `private val DEFAULT_STATUS_INTERVAL: Int` (instance val instead of companion-object val). Java computes the value once at class load; Scala computes it per instance. The field is private and only used to seed `statusIntervalMs`; value is always 10000 ms. No behavioral difference. Idiomatic Scala adaptation.
- `@Nullable String slotName` → `String | Null = null`: correct Scala 3 / Scala Native nullable union-type adaptation.
- `TimeUnit.MILLISECONDS.convert(time, format)` with implicit int→long widening → `TimeUnit.MILLISECONDS.convert(time.toLong, format).toInt`: explicit widening/narrowing, semantically identical.
