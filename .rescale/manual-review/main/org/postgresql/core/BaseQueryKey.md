# org/postgresql/core/BaseQueryKey.java
Port: scala-native-jdbc-postgres/src/main/scala/org/postgresql/core/BaseQueryKey.scala
Verdict: OK
Coverage: original 4 methods (toString, getSize, equals, hashCode), port 4; missing: none

## Findings
None.

## Accepted adaptations
- `private[core]` visibility replaces Java package-private; constructor also `private[core]` — exact equivalent.
- `equals(o: Any)` instead of `equals(@Nullable Object o)` — standard Scala override signature.
- `this eq o.asInstanceOf[AnyRef]` for reference equality instead of `this == o` — correct Scala idiom.
- `if/else` expression chains replace early `return false` statements — semantically identical.
