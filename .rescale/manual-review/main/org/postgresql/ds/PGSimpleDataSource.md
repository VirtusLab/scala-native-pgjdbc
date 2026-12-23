# org/postgresql/ds/PGSimpleDataSource.java
Port: scala-native-jdbc-postgres/src/main/scala/org/postgresql/ds/PGSimpleDataSource.scala
Verdict: OK
Coverage: original 5 methods, port 5; missing: none

## Findings
None.

## Accepted adaptations
- `unwrap`: Java uses an early-return pattern (`if assignable, return cast; throw`); Scala port uses an if/else with the throw in the else branch — semantically identical.
- `writeObject`/`readObject` carry `@throws` annotations in Scala (not required for private methods); harmless style difference.
- Java serialization hooks (`writeObject`/`readObject`) are ported verbatim but will not function on Scala Native (no Java object serialization); this is an inherent platform limitation, not a port error, and is consistent with the class still implementing `Serializable` as a marker.
