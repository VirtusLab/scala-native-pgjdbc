# org/postgresql/util/ExpressionProperties.java
Port: scala-native-jdbc-postgres/src/main/scala/org/postgresql/util/ExpressionProperties.scala
Verdict: S3
Coverage: original 4 methods, port 4; missing: none

## Findings
None.

## Accepted adaptations
- `getRawPropertyValue`: instead of `super.getProperty(key)`, reads directly from `(this: Hashtable[AnyRef, AnyRef]).get(key)`. The comment explains that on Scala Native's javalib, `Properties.getProperty(key)` delegates to the overridable `getProperty(key, null)`, which this class overrides, causing infinite recursion. Since `Properties.defaults` is always null in this class (only the no-arg `super()` is called), the two implementations are behaviorally identical. Marked with a detailed comment.
- `getProperty(key, defaultValue)`: return type narrowed from `@PolyNull String` (Java) to `String` (non-null in Scala). Because `defaultValue: String` is non-null in Scala's type system, the extra defensive guard `if (result == null) defaultValue else result` is dead code but causes no behavioral change. Unmarked, but harmless and idiomatic Scala.
- `EXPRESSION` regex pattern moved from a Java `static final` field to the companion object — standard Scala idiom.
- Own `defaults` field renamed to `defaultsArray` to avoid confusion with the inherited `Properties.defaults` field (which the Java version shadows via `@SuppressWarnings("HidingField")`).
