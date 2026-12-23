// Title: Properties.getProperty delegation is inverted (getProperty(k) -> getProperty(k, null) -> get(k))
// Status (2026-12-20): fixed on Scala Native main by #5392 (scala-native#5336), merged after 0.5.13; still reproduces on 0.5.13.
// Upstream: Scala Native javalib 0.5.12 (Scala 3.10.1)
// JDK: getProperty(key) reads the internal map directly (then `defaults`), and
//   getProperty(key, default) calls getProperty(key). Neither calls the overridable Hashtable.get.
// Actual: java/util/Properties.scala does the opposite: getProperty(key) calls getProperty(key, null),
//   which calls the overridable get(key). So:
//   (1) an overridden get() changes what getProperty returns;
//   (2) the common JDK idiom "override getProperty(k, d) and call super.getProperty(k)" recurses
//       forever; the process dies (stack overflow / signal) instead of returning "d".
// Run: ./repro.sh   (runs on Native and on the JVM)
//> using scala 3.10.1
//> using platform scala-native
//> using nativeVersion 0.5.13

class UpperGet extends java.util.Properties:
  override def get(k: Any): AnyRef = "from-get"

class WithDefault extends java.util.Properties:
  override def getProperty(k: String, d: String): String =
    val v = super.getProperty(k) // JDK: plain lookup. Native: calls this.getProperty(k, null) again
    if v == null then d else v

@main def run(): Unit =
  val p = new UpperGet; p.setProperty("k", "stored")
  val v1 = p.getProperty("k")
  if v1 == "stored" then println("OK: getProperty ignores overridden get(): " + v1)
  else println("BUG: getProperty goes through overridden get(): " + v1)

  println("calling WithDefault.getProperty(\"k\", \"d\") ...")
  System.out.flush()
  val v2 = new WithDefault().getProperty("k", "d")
  if v2 == "d" then println("OK: returned \"d\"") else println("BUG: returned " + v2)
