# test/jdbc4/jdbc41/SchemaTest.java
Port: scala-native-jdbc-postgres-tests/src/test/scala/tests/SchemaTests.scala
Verdict: S2
Coverage: original 12 test cases, port 12; missing: none

## Findings

- [S2] `usingSchema` (Scala line 105) vs `usingSchema` (Java line 103): The Java body is wrapped in `assertDoesNotThrow(() -> { ... }, "Could not find expected schema elements: ")` so a stray uncaught exception would be reported with that contextual message; the Scala version has no such wrapper. Any uncaught exception still fails the test, so the assertions are equivalent, but the diagnostic message on failure differs. Marked: no.

- [S2] `assertColType` helper message arguments (Scala line 88–89) vs Java line 215–216: Java passes `"sptest should point to schema1.sptest, thus column type should be INT"` and `"sptest should point to schema2.sptest, thus column type should be VARCHAR"`. Scala uses `"should be INT"` / `"should be VARCHAR"`. The assertion itself is identical; only the failure diagnostic differs. Marked: no.

- [S2] `currentSchemaPropertyNotVisibilityTableDuringFunctionCreation` and `currentSchemaPropertyNotVisibilityTableInsideFunction` (Scala lines 196–219, 245–275) vs Java lines 240–269, 283–307: Java uses Hamcrest `assertThat` with long descriptive messages that explain what the test is verifying. Scala replaces these with `assertEquals`/`assert` whose messages are shorter. The conditions checked are identical; only failure diagnostics differ. Marked: no.

- [S2] `currentSchemaPropertyVisibilityFunction` and `currentSchemaPropertyNotVisibilityTableInsideFunction` (Scala lines 221–243, 245–275) vs Java lines 272–280, 283–307: Java calls the helper test method `currentSchemaPropertyVisibilityTableDuringFunctionCreation()` to establish preconditions; Scala inlines equivalent setup logic (creates check_table and check_fun directly). The created objects are identical. Marked: no.

- [S2] `schemaPathDollarUser` (Scala line 161) vs `schemaPath$User` (Java line 180): Test name changed; `$` in a Scala identifier is valid but was replaced with `DollarUser`. No behavioral impact. Marked: no.

## Accepted adaptations

- JUnit 5 `@BeforeEach`/`@AfterEach` lifecycle replaced by munit `FunFixture` setup/teardown — expected JVM→Native framework adaptation.
- `try-with-resources` replaced by explicit `try/finally` blocks with `.close()` calls — idiomatic Scala Native equivalent.
- Scala port adds explicit `stmt.close()` in setUp/tearDown finally blocks; Java original leaves the statement open — a minor hygiene improvement, no semantic change.
- `assertDoesNotThrow` and Hamcrest matchers replaced by munit `assertEquals`/`assert` — expected JUnit 5 → munit adaptation.
