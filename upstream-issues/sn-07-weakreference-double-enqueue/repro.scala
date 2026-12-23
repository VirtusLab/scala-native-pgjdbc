// A WeakReference can be enqueued more than once
// Status (2026-12-20): FIXED in Scala Native 0.5.13 by #5368 (scala-native#5333); the text below describes 0.5.12.
// Upstream: Scala Native javalib 0.5.12 (java/lang/ref/WeakReference.scala: `enqueue()` only checks
//   an `enqueued` flag, which ReferenceQueue's dequeue resets via `markDequeued()`; a manual
//   `enqueue()` does not unlink the reference from WeakReferenceRegistry)
// Expected (JDK): a reference is enqueued at most once. After it was enqueued and polled,
//   `enqueue()` returns false and the GC never enqueues it again.
// Actual (Native):
//   A) r.enqueue(); q.poll(); r.enqueue() returns true and r shows up in the queue again;
//   B) r.enqueue(); q.poll(); then a GC that collects any weak referent puts r back in the queue
//      (enqueue() cleared r's referent, and r is still in the registry).
// Run: ./repro.sh   (or: scala-cli run repro.scala / scala-cli run --platform jvm repro.scala)
//> using scala 3.10.1
//> using platform scala-native
//> using nativeVersion 0.5.13
import java.lang.ref.{ReferenceQueue, WeakReference}

object Repro {
  val strong = new Object // the referents below stay strongly reachable

  // a weak reference whose referent is garbage: its collection makes the GC run the
  // weak-reference handler (allocated in its own frame to avoid conservative stack retention)
  @noinline def garbageWeakRef(): WeakReference[AnyRef] = new WeakReference[AnyRef](new Array[Byte](1000))

  def main(args: Array[String]): Unit = {
    // A) manual enqueue twice
    val qa = new ReferenceQueue[AnyRef]
    val a = new WeakReference[AnyRef](strong, qa)
    val first = a.enqueue()
    val polled = qa.poll() eq a
    val second = a.enqueue()
    val again = qa.poll() eq a
    println(s"A) enqueue()=$first, poll()==r: $polled, enqueue() again=$second, poll()==r again: $again")
    println(if (second || again) "BUG: A) a polled reference was enqueued a second time" else "OK: A) second enqueue() returned false")

    // B) manual enqueue, poll, then GC re-enqueues it
    val qb = new ReferenceQueue[AnyRef]
    val b = new WeakReference[AnyRef](strong, qb)
    b.enqueue()
    val polledB = qb.poll() eq b
    val trigger = (1 to 10).map(_ => garbageWeakRef())
    for (_ <- 1 to 10) { System.gc(); Thread.sleep(20) }
    val collected = trigger.count(_.get() == null)
    val reEnqueued = qb.poll() eq b
    println(s"B) poll()==r after enqueue(): $polledB; GC collected $collected/10 trigger referents; r back in queue after GC: $reEnqueued")
    println(
      if (reEnqueued) "BUG: B) the GC enqueued an already enqueued-and-polled reference again"
      else if (collected == 0) "INCONCLUSIVE: B) GC collected no weak referent, the handler may not have run"
      else "OK: B) the GC did not enqueue the reference again")
  }
}
