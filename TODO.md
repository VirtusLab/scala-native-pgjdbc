# TODO

Open follow-ups that are not tracked as re-scale issues. Remove an entry when it is done.

## Slice 3 review gaps (2026-11-17)

Slice 3 (commit ed7e4da) was only partly reviewed by re-scale auditors.

- [ ] **Full audits of files the Slice 3 suites depend on.** `PGProperty`, `util.ExpressionProperties` and
      `util.URLCoder` are marked `pass` in re-scale, but only by the October 2026 metric pass (`ratio=...` notes),
      not a line-by-line comparison with pgjdbc. `PGPropertyTests` exercises `PGProperty` heavily. Run
      `re-scale:port-auditor` on all three, record the verdicts, and fix the findings.
- [ ] **Independent review of the Slice 3 test-side changes** against pgjdbc's originals
      (`vendor/pgjdbc/pgjdbc/src/test/java/org/postgresql/test/jdbc2/PGPropertyTest.java`,
      `.../jdbc2/optional/BaseDataSourceTest.java`):
  - `.native/src/test/scala/tests/BeanIntrospection.scala`: does the macro follow `java.beans.Introspector`'s
    rules (getter/setter naming, `is` vs `get`, setter pairing by type, `decapitalize`)?
  - `tests/BeanProperty.scala` and both `PlatformTestAccess` files (`beanProperties`, `jndiRebindAndLookup`,
    `setSystemProperties`).
  - The edits to `PGPropertyTests` (`dataSourceProperties`, `isPresentWithParseURLResult`) and
    `BaseDataSourceTests.testJndi`: do they still test the same thing as pgjdbc on the JVM?

## Found during Slice 4 (2026-11-17)

- [ ] `core/v3/CompositeQuery.scala` lines 86 and 93: non-local `return` inside closures (compiler warning). It is
      implemented with a control exception, which a broad catch would swallow (same family as the boundary/break
      hazard). Check against pgjdbc and rewrite as a plain loop.
- [ ] `largeobject/BlobInputStream.scala` lines 125 and 244: `try` with neither `catch` nor `finally` (compiler
      warning). Check against pgjdbc for a dropped handler; the blob slice would hit it.
