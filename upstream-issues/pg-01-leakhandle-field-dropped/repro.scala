// Scala 3.10.1 drops a private val that is only used in the constructor, so an object registered
// Status (2026-12-20): not filed; pgjdbc 42.7.15 has the same code; still reproduces with Scala 3.10.1.
// with a cleaner/weak registry through such a field can be collected while its owner is alive.
//
// Background (pgjdbc, vendor/pgjdbc/pgjdbc/src/main/java/org/postgresql/):
//   jdbc/PgConnection.java:161   private final Object leakHandle = new Object();
//   jdbc/PgConnection.java:403   cleanable = LazyCleanerImpl.getInstance().register(leakHandle, finalizeAction);
//   util/StreamWrapper.java:145 / :78 — same pattern.
//   leakHandle is never read again. javac keeps the field and HotSpot in practice keeps it reachable
//   while the connection is, but JLS 12.6.1 permits collecting it early (util/LazyCleanerImpl.java:239
//   even comments out its "poor man's reachabilityFence"). Not reproduced on HotSpot here.
//
// Scala 3: a `private val` that is only referenced from the constructor becomes a constructor local
// (dotty transform/Constructors.scala), so a 1:1 Scala port has NO field: the handle is reachable only
// from the registry's weak/phantom reference and is collected as soon as the GC runs, while the owner
// is still alive. pgjdbc's cleaner then closes a live connection.
//
// Expected (Java semantics as written): PrivateOwner has a leakHandle field; the handle stays alive
//   while the owner is referenced.
// Actual: `javap -p PrivateOwner` shows no field (repro.sh prints it), and the WeakReference to its handle is cleared
//   after GC while the owner is still referenced (JVM and Scala Native). PublicOwner (non-private val)
//   keeps both.
//
// Run: ./repro.sh   (JVM incl. javap, then Scala Native)
//> using scala 3.10.1
//> using platform scala-native
//> using nativeVersion 0.5.14

import java.lang.ref.WeakReference

object Registry: // stands in for LazyCleaner.register(leakHandle, action)
  var refs = List.empty[(String, WeakReference[AnyRef])]
  def register(name: String, handle: AnyRef): Unit = refs ::= name -> new WeakReference(handle)

class PrivateOwner:
  private val leakHandle = new Object // as in pgjdbc: only passed to the registry
  Registry.register("PrivateOwner.leakHandle", leakHandle)

class PublicOwner:
  val leakHandle = new Object // workaround: non-private, so the field is kept
  Registry.register("PublicOwner.leakHandle", leakHandle)

@main def repro(): Unit =
  val owners = Array[AnyRef](new PrivateOwner, new PublicOwner) // both owners stay strongly reachable
  var i = 0
  while i < 20 do
    var garbage = List.fill(100000)(new Array[Byte](64)) // pressure so the GC really runs
    garbage = null
    System.gc()
    i += 1
  for (name, ref) <- Registry.refs.reverse do
    val cleared = ref.get() == null
    println(
      if cleared then s"BUG: $name was collected while its owner is still reachable"
      else s"OK: $name is alive")
  println(s"owners still reachable: ${owners.map(_.getClass.getName).mkString(", ")}")
