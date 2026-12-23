# org/postgresql/core/v3/Portal.java
Port: scala-native-jdbc-postgres/src/main/scala/org/postgresql/core/v3/Portal.scala
Verdict: S1
Coverage: original 6 methods, port 6; missing: none

## Findings
- [S1] `class Portal` / all package-private methods vs Java package-private: In Java the class and its non-interface methods (`getPortalName`, `getEncodedPortalName`, `getQuery`, `setCleanupRef`) are package-private (no modifier). In the Scala port the class and all these methods default to `public`; the equivalent of Java package-private in Scala 3 would be `private[v3]`. No comment explains this. Impact: internal implementation details (`Portal`, its constructor, and its helper methods) are now accessible to any code outside `org.postgresql.core.v3`, expanding the public API surface and breaking encapsulation of an internal class. Marked: no

## Accepted adaptations
- `@Nullable SimpleQuery` → `SimpleQuery | Null`: standard Scala 3 explicit-null style.
- `PhantomReference<?>` → `PhantomReference[?]`: standard Scala wildcard syntax.
- Primary constructor syntax replaces explicit field assignments in the Java constructor body — semantically identical.
