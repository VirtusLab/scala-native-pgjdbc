# org/postgresql/core/CommandCompleteParser.java
Port: scala-native-jdbc-postgres/src/main/scala/org/postgresql/core/CommandCompleteParser.scala
Verdict: OK
Coverage: original 8 members (constructor, getOid, getRows, set, parse, toString, equals, hashCode), port 8; missing: none

## Findings
None.

## Accepted adaptations
- `parse`: Java early `return` after first `set(...)` call replaced by an if/else structure — semantically identical.
- `set`: Java package-private (no modifier) → Scala `private[core]` — equivalent access scope.
- `equals`: Java `this == o` reference equality → Scala `this.eq(o.asInstanceOf[AnyRef])` — correct Scala idiom for reference equality on `Any`.
