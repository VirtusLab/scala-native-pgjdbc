# org/postgresql/hostchooser/HostChooserFactory.java
Port: scala-native-jdbc-postgres/src/main/scala/org/postgresql/hostchooser/HostChooserFactory.scala
Verdict: OK
Coverage: original 1 method, port 1; missing: none

## Findings
None.

## Accepted adaptations
- Java `public class` with a single `public static` method translated to Scala `object` — idiomatic Scala singleton, no behavioral change.
- Array access `hostSpecs[0]` → `hostSpecs(0)` — standard Scala syntax.
- Early return in the `if` branch replaced by an if/else expression — equivalent control flow in Scala.
