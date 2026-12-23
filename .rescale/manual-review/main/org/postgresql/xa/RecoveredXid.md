# org/postgresql/xa/RecoveredXid.java
Port: scala-native-jdbc-postgres/src/main/scala/org/postgresql/xa/RecoveredXid.scala
Verdict: OK
Coverage: original 7 methods (getFormatId, getGlobalTransactionId, getBranchQualifier, hashCode, equals, toString, xidToString, stringToXid), port 8; missing: none

## Findings
None.

## Accepted adaptations
- Static methods `xidToString` / `stringToXid` moved to companion object — standard Scala idiom, no behavioral change.
- Package-private Java class/fields (`int formatId`, etc.) rendered as `private[xa] var` — equivalent scope within the `xa` package.
- `equals(@Nullable Object o)` rendered as `equals(o: Any)` with pattern matching — semantics identical (null input correctly returns false via failed `Xid` pattern match).
- `RecoveredXid.class.getName()` rendered as `classOf[RecoveredXid].getName()` — identical at runtime.
- `new Object[]{s}` rendered as `Array[AnyRef](s)` for `setParameters` — identical.
