# replication/PGReplicationConnection.java
Port: scala-native-jdbc-postgres/src/main/scala/org/postgresql/replication/PGReplicationConnection.scala
Verdict: OK
Coverage: original 3 methods, port 3 methods; missing: none

## Findings
None.

## Accepted adaptations
- `interface` -> `trait`: standard Java-to-Scala idiom, no behaviour change.
- `@throws[SQLException]` annotation on `dropReplicationSlot`: Scala equivalent of `throws SQLException`; both sides declare the checked exception correctly.
- Javadoc `{@link PGProperty#REPLICATION}` reference in class-level comment converted to plain text `PGProperty.REPLICATION`; no code impact, `PGProperty` import was doc-only in the original.
