# util/internal/IntSet.java
Port: scala-native-jdbc-postgres/src/main/scala/org/postgresql/util/internal/IntSet.scala
Verdict: OK
Coverage: original 5 methods, port 5; missing: none

## Findings
None.

## Accepted adaptations
- `MAX_OID_TO_STORE_IN_BITSET` moved from `private static final int` on the class to `private val` in the companion object — idiomatic Scala, no behavior change.
- `addAll` for-each loop converted to explicit iterator with `.intValue()` call; NPE on null element is preserved.
- `add`/`remove`/`contains`: explicit `Integer.valueOf(value)` replaces Java autoboxing — equivalent.
- `toMutableSet`: `(int)(x / 0.75f)` cast converted to `(x / 0.75f).toInt` — both truncate toward zero; `result::add` method reference replaced by explicit lambda with `Integer.valueOf` — equivalent.
