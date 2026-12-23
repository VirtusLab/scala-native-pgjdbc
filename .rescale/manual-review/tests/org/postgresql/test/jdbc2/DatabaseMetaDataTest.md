# org/postgresql/test/jdbc2/DatabaseMetaDataTest.java
Port: scala-native-jdbc-postgres-tests/src/test/scala/tests/DatabaseMetaDataTests.scala
Verdict: S2
Coverage: original 77 test cases (x2 BinaryMode), port 77 (x2 BinaryMode Regular/Force); missing: none

## Findings
- [S2] `getUDTQualified`, `getUDT1`..`getUDT4` vs Java: the port no longer reads the columns the Java test reads but never asserts on: `TYPE_CAT`, `CLASS_NAME`, `DATA_TYPE`, `REMARKS` and `BASE_TYPE` in `getUDTQualified` (both lookups, upper- and lower-case), and `type_cat`, `type_schem` and `class_name` in getUDT1-4 (plus `remarks` in getUDT4). Impact: in Java those `getString`/`getInt` calls would throw if a column were missing or failed to decode, so they act as hidden checks. `getUDT5` still checks all 7 columns through lower-case `findColumn`, so little coverage is lost. Marked: no
- [S2] `crossReference*`, `foreignKey*`, `foreignKeysToUniqueIndexes*`, `multiColumnForeignKeys*`, `sameTableForeignKeys*`, `smallSerialColumns`, `smallSerialSequenceLikeColumns`: the port adds drops before creating tables (and the `smallserial_test_a_seq` sequence). It also reverses the drop order at the end (ww before vv, unlike Java's vv then ww). Impact: no change to assertions. These changes make up for the port's `TestUtil.dropTable`, which issues `DROP TABLE IF EXISTS x` without pgjdbc's `CASCADE` (testkit TestUtil.dropObject), so dropping a referenced table first would fail. That helper divergence is not explained here (or seen in TestUtil). Marked: no
- [S2] `tablePrivileges`/`viewPrivileges`/`materializedViewPrivileges` vs `relationPrivilegesHelper`: the helper is inlined three times. The port compares with `==`, which is null-safe, where Java uses `rs.getString("GRANTEE").equals(...)`, which would throw NPE on a null GRANTEE. Impact: the logic is otherwise the same. Marked: no
- [S2] `arrayTypeInfo`: `con.createArrayOf("integer", Array[Object]())` vs `new Integer[]{}`. The array's runtime class changes from Integer[] to Object[], so a different ArrayEncoding path may be exercised. The assertions (TYPE_NAME `_int4`) are unaffected. Marked: no
- [S3] `foreignKeysToUniqueIndexes_whenCatalogAndSchemaArgsEmpty` drops the trailing `_expect` from the Java test name. Name only.
- [S3] `identityColumns*`: the CREATE TABLE text has `, payload` where Java has `,payload`. Whitespace only.

## Accepted adaptations
- `@ParameterizedClass` over `BinaryMode.values()` becomes a loop over `BinaryMode.Regular/Force` with two FunFixtures; FORCE sets `PREPARE_THRESHOLD=-1` as in the original.
- `@BeforeEach`/`@AfterEach` become the fixtures' setup/teardown, with the same statements in the same order.
- Early `return` on old server versions and `@DisabledIfServerVersionBelow("9.2")` become munit `assume(...)`.
- try-with-resources becomes try/finally or explicit `close()`.
- Hamcrest `allOf(hasItem, hasItem, equalTo)` in `catalogs` becomes three equivalent asserts.
- `assertEquals` argument order is swapped in `tableTypes` (same check).
