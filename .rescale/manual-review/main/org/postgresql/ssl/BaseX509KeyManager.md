# ssl/BaseX509KeyManager.java
Port: scala-native-jdbc-postgres/src/main/scala/org/postgresql/ssl/BaseX509KeyManager.scala
Verdict: OK
Coverage: original 7 methods, port 7; missing: none

## Findings
None.

## Accepted adaptations
- Static methods (`validateKeyFilePermissions`, `validatePosixPermissions`, `validateWindowsAclPermissions`) moved to companion object — required Scala idiom for static members; semantics identical.
- `for (AclEntry entry : aclEntries)` enhanced for-each replaced with explicit `Iterator` loop in `validateWindowsAclPermissions` — functionally equivalent; likely needed because Scala Native javalib `java.util.List` iteration works more reliably with an explicit iterator in this context.
- `new String[]{}` → `new Array[String](0)` in `getServerAliases` — equivalent empty array.
- `principals.nn` call in `chooseClientAlias` after null-guard — correct Scala Nullable unwrap; safe at that point.
