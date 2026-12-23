# util/LazyCleanerImpl.java
Port: scala-native-jdbc-postgres/src/main/scala/org/postgresql/util/LazyCleanerImpl.scala
Verdict: OK
Coverage: original 7 methods (register, isThreadRunning, checkEmpty, add, startThread, remove, Node.clean/onClean), port 7; missing: none

## Findings
None.

## Accepted adaptations
- `assert obj != action` omitted: Java asserts are disabled by default (no -ea flag) so this never ran; noted in comment.
- `Thread.currentThread().setContextClassLoader(null)` omitted: Scala Native has no class loaders; marked with comment.
- `break` in `InterruptedException` handler replaced by `var running = false` flag: boundary/break throws on Native and runs the system unwinder; marked with comment.
- Static inner class `RefQueueBlocker` moved to companion object: idiomatic Scala equivalent of a Java `private static` nested class; no behavioral change.
- `Node.next`/`Node.prev` renamed to `Node.nextNode`/`Node.prevNode`: `java.lang.ref.Reference` already declares a `final next` field on Scala Native's javalib; marked with comment.
- `this::checkEmpty` method reference replaced by `new BooleanSupplier { def getAsBoolean() = checkEmpty() }`: equivalent SAM lambda.
- `locally { while (...) { ... } }` wrapper: cosmetic Scala block scope, no behavioral effect.
