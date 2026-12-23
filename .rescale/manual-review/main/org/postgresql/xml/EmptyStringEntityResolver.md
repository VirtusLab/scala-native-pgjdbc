# org/postgresql/xml/EmptyStringEntityResolver.java
Port: scala-native-jdbc-postgres/src/main/scala/org/postgresql/xml/EmptyStringEntityResolver.scala
Verdict: S3
Coverage: original 1 method, port 1 method; missing: none

## Findings
- [S3] `resolveEntity` throws `UnsupportedOperationException("EmptyStringEntityResolver not supported on Scala Native")` instead of returning `new InputSource(new StringReader(""))`. The original silently suppresses external entity resolution; the port surfaces any accidental call as a hard failure. Marked: yes (Scaladoc comment on the class explains XML factories are not supported on Scala Native).

## Accepted adaptations
- `INSTANCE` moved from a Java `public static final` field to a Scala companion-object `val` — equivalent public API surface.
- `resolveEntity` throws instead of returning an empty InputSource; justified by the absence of XML factory support on Scala Native, documented in the class-level Scaladoc comment.
