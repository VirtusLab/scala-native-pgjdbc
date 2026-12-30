// munit 1.3.6: an exception thrown by a user's equals() inside assertEquals loses every frame
// Status (2026-12-20): not filed; still reproduces on munit 1.3.7.
// below the assertion, so the stack trace does not show where it was thrown.
//
// Expected: the reported stack trace of the RuntimeException contains Weird.equals and
//   Weird.checkInvariant (the helper that actually throws), like any other exception.
// Actual: munit wraps `compare.isEqual(obtained, expected)` in StackTraces.dropInside
//   (munit/Assertions.scala:135-136) and filterCallStack (munit/internal/console/StackTraces.scala:27-50)
//   drops every frame up to dropInside + 3 for ANY exception, not just munit's own
//   ComparisonFailException. Only the test-body frame remains. Running with `-F` (no trimming)
//   brings the frames back.
//
// On Scala Native the munit reporter prints no frames at all (not even with -F, not even for a plain
// throw), so the second test applies munit's own StackTraces.trimStackTrace (what MUnitRunner does
// unless -F is given) to the intercepted exception and prints the frames before and after.
//
// Run: ./repro.sh   (JVM with and without -F, and Scala Native)
//   or: scala-cli test repro.test.scala [--platform jvm] [-- -F]
//> using scala 3.10.1
//> using platform scala-native
//> using nativeVersion 0.5.14
//> using test.dep org.scalameta::munit::1.3.7

final class Weird(val n: Int):
  private def checkInvariant(): Unit =
    if n < 0 then throw new RuntimeException(s"invariant broken: n=$n")
  override def equals(other: Any): Boolean =
    checkInvariant()
    other match
      case w: Weird => w.n == n
      case _        => false
  override def hashCode: Int = n

class ReproSuite extends munit.FunSuite:
  test("equals throws inside assertEquals") {
    assertEquals(new Weird(-1), new Weird(1))
  }

  test("mechanism: trimStackTrace drops the equals frames") {
    val e = intercept[RuntimeException](assertEquals(new Weird(-1), new Weird(1)))
    def has(f: String) = e.getStackTrace.exists(el => s"${el.getClassName}.${el.getMethodName}" == f)
    println(s"before trim: Weird.equals=${has("Weird.equals")} Weird.checkInvariant=${has("Weird.checkInvariant")}")
    munit.internal.console.StackTraces.trimStackTrace(e)
    println(s"after trim:  Weird.equals=${has("Weird.equals")} Weird.checkInvariant=${has("Weird.checkInvariant")}")
    println(
      if has("Weird.equals") then "OK: frames of the throwing equals survive trimming"
      else "BUG: trimming removed the frames where the exception was thrown")
  }
