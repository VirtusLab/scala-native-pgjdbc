// A null cause passed to a Throwable constructor counts as "not set", so initCause succeeds afterwards
// Upstream: Scala Native javalib 0.5.13 (java/lang/Throwables.scala: the cause field `e` doubles as the "unset" marker;
//   initCause throws only `if (e != null)`)
// Expected (JDK): a constructor that takes a cause initialises it, even to null; a later initCause throws
//   IllegalStateException("Can't overwrite cause with ...") (Throwable javadoc: "at most once", and the
//   constructors with a cause argument count as that once). The JDK marks "not set" with cause == this.
// Actual (Native): initCause succeeds and getCause returns the new cause. With a non-null constructor cause both agree.
// Run: ./repro.sh
//> using scala 3.10.1
//> using platform scala-native
//> using nativeVersion 0.5.14

object Repro {
  private def check(label: String, t: Throwable): Unit = {
    val outcome =
      try { t.initCause(new RuntimeException("late")); s"initCause succeeded, getCause = ${t.getCause}" }
      catch { case e: IllegalStateException => s"initCause threw IllegalStateException" }
    val ok = outcome.startsWith("initCause threw")
    println(if (ok) s"OK: $label: $outcome" else s"BUG: $label: $outcome (expected IllegalStateException)")
  }

  def main(args: Array[String]): Unit = {
    check("new Exception(\"m\", null)", new Exception("m", null))
    check("new Exception(null: Throwable)", new Exception(null: Throwable))
    check("new RuntimeException(\"m\", null)", new RuntimeException("m", null))
    // Control: a non-null constructor cause is fixed on both platforms.
    check("new Exception(\"m\", new Error(\"c\"))", new Exception("m", new Error("c")))
  }
}
