# hostchooser/HostChooser.java
Port: scala-native-jdbc-postgres/src/main/scala/org/postgresql/hostchooser/HostChooser.scala
Verdict: OK
Coverage: original 1 method, port 1; missing: none

## Findings
None.

## Accepted adaptations
- `public interface` → `trait`: idiomatic Scala; traits are public by default.
- `Iterable<CandidateHost>` → `java.lang.Iterable[CandidateHost]`: same type, fully qualified in Scala to disambiguate from `scala.collection.Iterable`.
