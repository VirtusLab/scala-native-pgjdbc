// SoftReference is a strong reference: never cleared, even right before OutOfMemoryError
// Status (2026-12-20): FIXED in Scala Native 0.5.13 by #5368 (scala-native#5332); the text below describes 0.5.12. Immix and Commix only; soft references stay strong under Boehm.
// Upstream: Scala Native javalib 0.5.12 (java/lang/ref/SoftReference.scala: only
//   `extends Reference[T](referent)`; no GC registration, no clearing, the queue is ignored)
// Expected (JDK): "All soft references to softly-reachable objects are guaranteed to have been
//   cleared before the virtual machine throws an OutOfMemoryError." The 64 MB softly-reachable
//   array is cleared (and its reference enqueued) once the heap fills up.
// Actual (Native): the SoftReference keeps the array alive until the heap is exhausted; the
//   program dies (Native aborts with "Out of heap space") with the soft referent still set.
// Run: ./repro.sh  (runs with a 256 MB heap: GC_MAXIMUM_HEAP_SIZE=256m on Native, -Xmx256m on the JVM)
//> using scala 3.10.1
//> using platform scala-native
//> using nativeVersion 0.5.14
import java.lang.ref.{ReferenceQueue, SoftReference}

object Repro {
  @noinline def makeSoft(q: ReferenceQueue[AnyRef]): SoftReference[AnyRef] =
    new SoftReference[AnyRef](new Array[Byte](64 << 20), q)

  // Read the referent only inside a non-inlined frame: Scala Native scans stacks and registers
  // conservatively, so a referent returned by `soft.get()` into main's frame can stay strongly reachable
  // from a stale slot and make the reproducer report a bug that is not there (seen on 0.5.13).
  @noinline def cleared(s: SoftReference[AnyRef]): Boolean = s.get() == null

  def main(args: Array[String]): Unit = {
    val q = new ReferenceQueue[AnyRef]
    val soft = makeSoft(q)
    val hog = new java.util.ArrayList[Array[Byte]]()
    try {
      var i = 0
      while (i < 64 && !cleared(soft)) { // up to 64 x 8 MB = 512 MB, twice the heap limit
        i += 1
        hog.add(new Array[Byte](8 << 20))
        println(s"allocated ${i * 8} MB more, soft referent cleared: ${cleared(soft)}")
      }
      hog.clear()
      if (cleared(soft))
        println(s"OK: SoftReference cleared under memory pressure (enqueued: ${q.poll() eq soft})")
      else println("INCONCLUSIVE: no memory pressure (heap limit not applied?)")
    } catch {
      case e: OutOfMemoryError =>
        hog.clear()
        println(s"BUG: $e thrown while the SoftReference still holds its referent (cleared: ${cleared(soft)})")
    }
  }
}
