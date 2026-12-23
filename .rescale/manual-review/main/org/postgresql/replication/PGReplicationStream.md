# replication/PGReplicationStream.java
Port: scala-native-jdbc-postgres/src/main/scala/org/postgresql/replication/PGReplicationStream.scala
Verdict: OK
Coverage: original 10 methods, port 10; missing: none

## Findings
None.

## Accepted adaptations
- `ByteBuffer | Null` replaces `@Nullable ByteBuffer` — idiomatic Scala 3 union-type nullability.
- `trait` replaces `interface` — Scala equivalent; no behavioral difference for a pure abstract type.
- `CommonOptions` import dropped — it appeared only in Javadoc `{@link ...}` tags; the port simplified the doc comments and no longer references it.
- Javadoc condensed to ScalaDoc — documentation only, no behavioral impact.
