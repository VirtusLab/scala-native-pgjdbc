// PhantomReference is never enqueued
// Status (2026-12-20): FIXED in Scala Native 0.5.13 by #5368 (scala-native#5331); the text below describes 0.5.12.
// Upstream: Scala Native javalib 0.5.12 (java/lang/ref/PhantomReference.scala:
//   `extends Reference[T](null)`; the referent and the queue are dropped, and only WeakReference
//   registers with WeakReferenceRegistry)
// Expected (JDK): once the referents are unreachable and a GC ran, the references are enqueued.
// Actual (Native): 0 of 1000 PhantomReferences are enqueued; the same program with WeakReference
//   enqueues them, so GC and the queue work.
// Run: ./repro.sh   (or: scala-cli run repro.scala / scala-cli run --platform jvm repro.scala)
//> using scala 3.10.1
//> using platform scala-native
//> using nativeVersion 0.5.13
import java.lang.ref.{PhantomReference, Reference, ReferenceQueue, WeakReference}

object Repro {
  val N = 1000

  // allocate in a separate frame so no referent stays on the (conservatively scanned) stack
  @noinline def make(phantom: Boolean, q: ReferenceQueue[AnyRef]): Array[Reference[AnyRef]] =
    Array.fill[Reference[AnyRef]](N) {
      if (phantom) new PhantomReference[AnyRef](new Array[Byte](1000), q)
      else new WeakReference[AnyRef](new Array[Byte](1000), q)
    }

  def countEnqueued(phantom: Boolean): Int = {
    val q = new ReferenceQueue[AnyRef]
    val refs = make(phantom, q) // keep the references themselves reachable
    for (_ <- 1 to 10) { System.gc(); Thread.sleep(20) }
    Thread.sleep(200)
    var n = 0
    while (q.poll() != null) n += 1
    if (refs.length != N) throw new AssertionError
    n
  }

  def main(args: Array[String]): Unit = {
    val weak = countEnqueued(phantom = false)
    val phantom = countEnqueued(phantom = true)
    println(s"WeakReference:    $weak / $N enqueued")
    println(s"PhantomReference: $phantom / $N enqueued")
    if (weak < N / 2) println("INCONCLUSIVE: the WeakReference control was not enqueued either")
    else if (phantom == 0) println("BUG: no PhantomReference was enqueued")
    else println("OK: PhantomReferences are enqueued")
  }
}
