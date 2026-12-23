# org/postgresql/jdbc/PgDatabaseMetaData.java
Port: scala-native-jdbc-postgres/src/main/scala/org/postgresql/jdbc/PgDatabaseMetaData.scala
Verdict: S3
Coverage: original 190 methods (incl. anonymous Comparator.compare, static helpers), port 190; missing: none

## Findings
- [S3] `getDefaultTransactionIsolation` vs Java try-with-resources: expanded by hand into nested try/catch/finally that closes rs then stmt and adds close failures as suppressed. Same close order and exception behavior; `case "read committed" | _` matches the `default` fall-through. Marked: yes
- [S3] `object PgDatabaseMetaData { tableTypeClauses, parseACLArray, addACLPrivileges }` vs Java `private static` members/static initializer: moved to the companion object. Same contents, keys and clause strings (including the upstream `SYSTEM INDEX`/NOSCHEMAS `'v'` quirk, kept as is). Idiom only. Marked: no (standard static -> companion mapping)
- [S3] `Arrays.sort(x.asInstanceOf[Array[Object]])` in getTableTypes/getColumnPrivileges/getTablePrivileges vs `Arrays.sort(String[])`: natural-order sort of the same Strings, so the result is identical. Marked: no (idiom)
- [S3] `protected` members (`connection`, `getMaxIndexKeys`, `getMaxNameLength`, `escapeQuotes`, `getPrimaryUniqueKeys`, `getImportedExportedKeys`, `createMetaDataStatement`) are now `protected[jdbc]`. This widens access to the package, which callers in the package such as PgResultSet need. No change in behavior. Marked: no
- [S3] `funcs += "" + ',' + ...`, `"" + DatabaseMetaData.functionResultUnknown + " "`, `for` loops turned into `while`/iterators, `getUDTs` params copied into `*Var` locals: all equivalent to the Java string concatenation and reassignment. Marked: no (idiom)

I compared all SQL text, Field names and OIDs, tuple indices, version gates (8_3, 8_4, 9_0, 9_2, 9_6, 10, 11, 12, 18), exception messages and SQLStates (UNEXPECTED_ERROR), close ordering, the getTypeInfo sort comparator and the ACL parsing state machine. All match the original.

## Accepted adaptations
- try-with-resources expansion in getDefaultTransactionIsolation (marked by a comment, faithful)
- `String | Null` / `Array[Byte] | Null` nullability in place of checker-framework `@Nullable`
- `@nowarn("cat=deprecation")` in place of `@SuppressWarnings("deprecation")`
