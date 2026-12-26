// Title: (feature request check) public Long <-> Ptr conversion for C callback user data
// Status (2026-12-20): not reproduced (public API exists since 0.5.12), not filed.
// Upstream: Scala Native 0.5.12 (nativelib scala.scalanative.unsafe)
// Need: CFuncPtr callbacks cannot capture, so an id (Long) is passed through a C `void*` user-data argument.
// Finding: a public API exists: `id.toSize.toPtr[Byte]` (unsafe.Size.toPtr) and `ptr.toLong` (unsafe.Ptr.toLong),
//          so internal Intrinsics.castLongToRawPtr / castRawPtrToLong are not needed.
//          Caveat: id 0 becomes a NULL pointer, which arrives in the callback as a `null` Ptr, and
//          `null.toLong` throws NullPointerException (castRawPtrToLong would give 0). Guard with `== null`,
//          or never use 0 as an id.
// The program round-trips Longs through a real C callback taking `void*` (libc bsearch passes the key
// pointer to the comparator), using no Intrinsics.
// Run: ./repro.sh   (or: scala-cli run repro.scala)
//> using scala 3.10.1
//> using platform scala-native
//> using nativeVersion 0.5.14

import scala.scalanative.unsafe.*
import scala.scalanative.unsigned.*

@extern object C:
  def bsearch(key: CVoidPtr, base: CVoidPtr, n: CSize, size: CSize,
              cmp: CFuncPtr2[CVoidPtr, CVoidPtr, CInt]): CVoidPtr = extern

object Callback:
  @volatile var seen: Long = -1L
  // The callback receives the "user data" (the key) as void*; it must not capture anything.
  val cmp: CFuncPtr2[CVoidPtr, CVoidPtr, CInt] = (key: CVoidPtr, _: CVoidPtr) =>
    seen = if key == null then 0L else key.toLong // public: unsafe.Ptr.toLong (NPE on a null Ptr)
    0

@main def main(): Unit =
  for id <- Seq(0L, 42L, 0x7fffffff00000001L) do
    val userData: Ptr[Byte] = id.toSize.toPtr[Byte] // public: Long.toSize, unsafe.Size.toPtr
    val one = stackalloc[Int]()
    C.bsearch(userData, one, 1.toUSize, 4.toUSize, Callback.cmp)
    if Callback.seen == id then println(s"OK: id $id round-tripped through void* with public API")
    else println(s"BUG: id $id came back as ${Callback.seen}")
