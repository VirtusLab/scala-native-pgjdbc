# org/postgresql/util/StreamWrapper.java
Port: scala-native-jdbc-postgres/src/main/scala/org/postgresql/util/StreamWrapper.scala
Verdict: OK
Coverage: original 7 methods + 3 constructors + 1 static helper, port 7 methods + 3 constructors + 1 companion helper; missing: none

## Findings
None.

## Accepted adaptations
- `leakHandle` widened from `private` to `private[util]`: marked with a detailed comment explaining that the Scala Native optimizer can eliminate a `private` write-only field, causing the GC to collect the leak handle while the owner is still alive and fire the LazyCleaner action on a live connection. Making it package-private prevents elimination. Justified.
- `final` fields (`stream`, `rawData`, `offset`, `length`) changed to `var`: necessary because Scala secondary constructors must delegate to the primary first, so the InputStream-only constructor cannot set `val` fields in its body. Marked with a class-level comment explaining the pattern.
- Java `try`-with-resources on `diskOutputStream` replaced by `scala.util.Using.resource`: semantically equivalent — `Using.resource` suppresses close-time exceptions onto the body exception when the body already threw, matching Java's try-with-resources suppression contract. Annotated with `// Java try-with-resources` comment.
- `.asInstanceOf[...]` casts in `getStream()` and `close()`: required by the Scala `T | Null` union type after null-checks; purely mechanical type-system adaptation with no runtime effect.
