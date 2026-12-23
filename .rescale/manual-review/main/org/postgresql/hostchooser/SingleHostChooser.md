# org/postgresql/hostchooser/SingleHostChooser.java
Port: scala-native-jdbc-postgres/src/main/scala/org/postgresql/hostchooser/SingleHostChooser.scala
Verdict: OK
Coverage: original 1 method (`iterator()`), port 1; missing: none

## Findings
None.

## Accepted adaptations
- Java package-private class/constructor → Scala `private[hostchooser]` (correct idiomatic equivalent).
- Explicit Java constructor replaced by Scala primary constructor with field initializer inline (pure Scala idiom, semantically identical).
