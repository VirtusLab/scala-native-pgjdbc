// Title: InvocationTargetException / UndeclaredThrowableException have no constructors taking a Throwable and no accessors
// Status (2026-12-20): FIXED in Scala Native 0.5.13 by #5089 (scala-native#5337); the text below describes 0.5.12.
// Upstream: Scala Native javalib 0.5.12 (Scala 3.10.1)
// JDK: both have (Throwable) and (Throwable, String) constructors, plus getTargetException() and
//   getUndeclaredThrowable(). This compiles because scalac sees the JDK.
// Actual: javalib's java/lang/reflect/{InvocationTargetException,UndeclaredThrowableException}.scala are
//   bare `class X extends ...Exception`; nativeLink fails with "Unknown constructor/method".
// Run: ./repro.sh  (JVM: `scala-cli run --platform jvm repro.scala -- run` prints the values)
// Exactly ONE reference per `ref(...)` line: repro.sh maps linker errors back to line numbers.
//> using scala 3.10.1
//> using platform scala-native
//> using nativeVersion 0.5.13
import java.lang.reflect.{InvocationTargetException as ITE, UndeclaredThrowableException as UTE}

def ref(label: String)(v: Any): Unit = println(s"OK: $label -> $v")
def cause = new RuntimeException("cause")

@main def run(args: String*): Unit =
  if args.nonEmpty then
    ref("new InvocationTargetException(Throwable)")(new ITE(cause))
    ref("new InvocationTargetException(Throwable, String)")(new ITE(cause, "msg"))
    ref("InvocationTargetException.getTargetException()")(new ITE(cause).getTargetException())
    ref("new UndeclaredThrowableException(Throwable)")(new UTE(cause))
    ref("new UndeclaredThrowableException(Throwable, String)")(new UTE(cause, "msg"))
    ref("UndeclaredThrowableException.getUndeclaredThrowable()")(new UTE(cause).getUndeclaredThrowable())
  println("OK: linked")
